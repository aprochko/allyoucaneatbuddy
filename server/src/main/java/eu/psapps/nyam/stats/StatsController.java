package eu.psapps.nyam.stats;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.common.ApiException;
import eu.psapps.nyam.goal.GoalRepository;
import eu.psapps.nyam.profile.Profile;
import eu.psapps.nyam.profile.ProfileAccess;
import eu.psapps.nyam.profile.ProfileRepository;
import eu.psapps.nyam.tips.TipAdvisor;
import eu.psapps.nyam.tips.TipEngine;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Statistics, advice, weight and water, and the family at a glance. */
@RestController
public class StatsController {

    public record WeightInput(LocalDate date, @DecimalMin("20") @DecimalMax("300") double weightKg) {}

    public record WaterInput(LocalDate day, @Min(50) @Max(2000) int ml) {}

    public record WaterView(LocalDate day, int ml, int targetMl) {}

    /** One member's today, without ranking anyone. */
    public record Member(UUID profileId, String name, String color, int age, boolean self, Profile.TeenView teenView,
            double kcal, int targetKcal, double protein, double targetProtein, double fiber, double targetFiber,
            int waterMl, int targetWaterMl, String lastAt, boolean logged, int streak, int weekFullDays,
            int weekKcalHit, TipEngine.Tip topTip) {}

    private final StatsService stats;
    private final ProfileAccess access;
    private final ProfileRepository profiles;
    private final GoalRepository goals;
    private final JdbcClient jdbc;
    private final TipAdvisor advisor;

    public StatsController(StatsService stats, ProfileAccess access, ProfileRepository profiles, GoalRepository goals,
            JdbcClient jdbc, TipAdvisor advisor) {
        this.advisor = advisor;
        this.stats = stats;
        this.access = access;
        this.profiles = profiles;
        this.goals = goals;
        this.jdbc = jdbc;
    }

    /** The {@code days} days ending {@code to} (today by default). */
    @GetMapping("/api/profiles/{id}/stats")
    public StatsView stats(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @RequestParam(defaultValue = "7") int days, @RequestParam(required = false) LocalDate to) {
        if (days < 1 || days > 366) {
            throw ApiException.bad("days_range");
        }
        Profile p = access.read(user, id);
        LocalDate end = to == null ? stats.today() : to;
        return stats.stats(user, p, end.minusDays(days - 1), end);
    }

    @GetMapping("/api/profiles/{id}/tips")
    public List<TipEngine.Tip> tips(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @RequestParam(required = false) LocalDate day) {
        Profile p = access.read(user, id);
        LocalDate d = day == null ? stats.today() : day;
        return advisor.with(user, p, d, stats.tips(user, p, d));
    }

    /** A weighing; the newest one is also the profile's weight, which the targets use. */
    @PostMapping("/api/profiles/{id}/weights")
    @Transactional
    public List<StatsView.Weight> addWeight(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @Valid @RequestBody WeightInput in) {
        Profile p = access.write(user, id);
        LocalDate day = in.date() == null ? stats.today() : in.date();
        if (day.isAfter(stats.today())) {
            throw ApiException.bad("future_day");
        }
        double kg = Math.round(in.weightKg() * 10) / 10.0;
        goals.recordWeight(id, day, kg);
        LocalDate newest = jdbc.sql("SELECT max(measured_on) FROM body_measurements WHERE profile_id = ? "
                + "AND weight_kg IS NOT NULL").param(id).query(LocalDate.class).single();
        if (day.equals(newest)) {
            jdbc.sql("UPDATE profiles SET weight_kg = ?, updated_at = now() WHERE id = ?").params(kg, id).update();
        }
        return weights(user, id, 365);
    }

    @GetMapping("/api/profiles/{id}/weights")
    public List<StatsView.Weight> weights(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @RequestParam(defaultValue = "365") int days) {
        Profile p = access.read(user, id);
        if (StatsService.weightHidden(user, p, stats.today())) {
            return List.of();
        }
        return jdbc.sql("""
                        SELECT measured_on, weight_kg FROM body_measurements
                        WHERE profile_id = ? AND weight_kg IS NOT NULL AND measured_on >= ? ORDER BY measured_on""")
                .params(id, stats.today().minusDays(days))
                .query((rs, i) -> new StatsView.Weight(rs.getObject("measured_on", LocalDate.class),
                        rs.getDouble("weight_kg")))
                .list();
    }

    @DeleteMapping("/api/profiles/{id}/weights/{date}")
    public void deleteWeight(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @PathVariable LocalDate date) {
        access.write(user, id);
        jdbc.sql("UPDATE body_measurements SET weight_kg = NULL WHERE profile_id = ? AND measured_on = ?")
                .params(id, date).update();
    }

    @PostMapping("/api/profiles/{id}/water")
    public WaterView addWater(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @Valid @RequestBody WaterInput in) {
        access.write(user, id);
        LocalDate day = in.day() == null ? stats.today() : in.day();
        jdbc.sql("INSERT INTO water_log (profile_id, drunk_on, ml, created_by) VALUES (?, ?, ?, ?)")
                .params(id, day, in.ml(), user.id()).update();
        return water(user, id, day);
    }

    /** Takes back the last glass of the day. */
    @DeleteMapping("/api/profiles/{id}/water/{day}")
    public WaterView removeWater(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @PathVariable LocalDate day) {
        access.write(user, id);
        jdbc.sql("""
                        DELETE FROM water_log WHERE id = (SELECT id FROM water_log WHERE profile_id = ? AND drunk_on = ?
                                                          ORDER BY created_at DESC LIMIT 1)""")
                .params(id, day).update();
        return water(user, id, day);
    }

    @GetMapping("/api/profiles/{id}/water/{day}")
    public WaterView water(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @PathVariable LocalDate day) {
        Profile p = access.read(user, id);
        int ml = jdbc.sql("SELECT coalesce(sum(ml), 0) FROM water_log WHERE profile_id = ? AND drunk_on = ?")
                .params(id, day).query(Integer.class).single();
        var s = stats.stats(user, p, day, day);
        return new WaterView(day, ml, s.days().get(0).target().waterMl());
    }

    /** Everyone's day at once, in the family's own order. */
    @GetMapping("/api/family/overview")
    public List<Member> overview(@AuthenticationPrincipal AuthUser user, @RequestParam(required = false) LocalDate day) {
        LocalDate d = day == null ? stats.today() : day;
        List<Member> out = new ArrayList<>();
        for (Profile p : profiles.findAll(user.familyId())) {
            StatsView week = stats.stats(user, p, d.minusDays(6), d);
            var today = week.days().get(week.days().size() - 1);
            var tips = advisor.with(user, p, d, stats.tips(user, p, d));
            out.add(new Member(p.id(), p.name(), p.color(), p.ageOn(d), user.id().equals(p.userId()), p.teenView(),
                    today.kcal(), today.target().kcal(), today.protein(), today.target().protein(), today.fiber(),
                    today.target().fiber(), today.waterMl(), today.target().waterMl(), today.lastAt(),
                    today.logged(), week.streak().current(), week.fullDays(), week.hit().kcal(),
                    tips.isEmpty() ? null : tips.get(0)));
        }
        return out;
    }
}
