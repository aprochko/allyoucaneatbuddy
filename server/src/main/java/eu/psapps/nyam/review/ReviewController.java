package eu.psapps.nyam.review;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.common.ApiException;
import eu.psapps.nyam.profile.Profile;
import eu.psapps.nyam.profile.ProfileAccess;
import eu.psapps.nyam.stats.StatsService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/**
 * The week before today, reviewed by Claude. Kept per profile, week and reader: at most one call per profile and
 * reader a day, since the week only moves on at midnight.
 */
@RestController
public class ReviewController {

    public record ReviewView(LocalDate from, LocalDate to, Review review, Instant createdAt) {}

    private final ProfileAccess access;
    private final StatsService stats;
    private final WeekReviewer reviewer;
    private final JdbcClient jdbc;
    private final JsonMapper json;

    private final eu.psapps.nyam.ai.AiUsage usage;

    public ReviewController(ProfileAccess access, StatsService stats, WeekReviewer reviewer, JdbcClient jdbc,
            JsonMapper json, eu.psapps.nyam.ai.AiUsage usage) {
        this.usage = usage;
        this.access = access;
        this.stats = stats;
        this.reviewer = reviewer;
        this.jdbc = jdbc;
        this.json = json;
    }

    public static WeekReviewer.Audience audience(AuthUser user, Profile p, LocalDate day) {
        if (StatsService.parentView(user, p, day)) {
            return WeekReviewer.Audience.PARENT;
        }
        return p.ageOn(day) < 18 ? WeekReviewer.Audience.TEEN : WeekReviewer.Audience.SELF;
    }

    @GetMapping("/api/profiles/{id}/review")
    public ResponseEntity<ReviewView> get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        Profile p = access.read(user, id);
        LocalDate end = stats.today().minusDays(1);
        return cached(id, end, audience(user, p, end)).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/api/profiles/{id}/review")
    public ReviewView create(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        Profile p = access.read(user, id);
        LocalDate end = stats.today().minusDays(1);
        var audience = audience(user, p, end);
        var existing = cached(id, end, audience);
        if (existing.isPresent()) {
            return existing.get();
        }
        var week = stats.stats(user, p, end.minusDays(6), end);
        if (week.fullDays() < 4) {
            throw ApiException.bad("review_need_days");
        }
        var tips = stats.tips(user, p, stats.today()).stream()
                .filter(t -> t.scope() == eu.psapps.nyam.tips.TipEngine.Scope.WEEK).toList();
        String question = WeekReviewer.ask(week, tips, audience, p.name(), p.ageOn(end));
        Review review = usage.as(user.id(), "review", () -> reviewer.review(question));
        jdbc.sql("""
                        INSERT INTO ai_reviews (profile_id, week_end, audience, body) VALUES (?, ?, ?, ?::jsonb)
                        ON CONFLICT (profile_id, week_end, audience) DO NOTHING""")
                .params(id, end, audience.name(), json.writeValueAsString(review)).update();
        return cached(id, end, audience).orElseThrow();
    }

    private java.util.Optional<ReviewView> cached(UUID id, LocalDate end, WeekReviewer.Audience audience) {
        return jdbc.sql("SELECT body, created_at FROM ai_reviews WHERE profile_id = ? AND week_end = ? AND audience = ?")
                .params(id, end, audience.name())
                .query((rs, i) -> new ReviewView(end.minusDays(6), end,
                        json.readValue(rs.getString("body"), Review.class),
                        rs.getTimestamp("created_at").toInstant()))
                .optional();
    }
}
