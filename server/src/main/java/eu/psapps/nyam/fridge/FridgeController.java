package eu.psapps.nyam.fridge;

import eu.psapps.nyam.ai.AiUsage;
import eu.psapps.nyam.ai.FoodRecognizer;
import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.common.ApiException;
import eu.psapps.nyam.config.NyamProperties;
import eu.psapps.nyam.plan.PlanRepository;
import eu.psapps.nyam.profile.Profile;
import eu.psapps.nyam.profile.ProfileRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * What the family has at home: a list kept up to date from photos of the shelves (the person ticks the proposed
 * changes) and by hand, written off when a planned dish is cooked, with what spoils soon and dish ideas from it.
 */
@RestController
public class FridgeController {

    private static final Logger log = LoggerFactory.getLogger(FridgeController.class);
    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png", "image/webp", "image/gif");
    private static final int MAX_PHOTOS = 6;

    public record ItemView(UUID id, String name, Double qty, Fridge.Unit unit, Double gramsPerUnit,
            LocalDate expires, boolean approx, Long daysLeft) {}

    public record FridgeView(List<ItemView> items, List<Fridge.Soon> soon) {}

    public record IdeasView(List<FridgeRepository.Idea> ideas) {}

    public record ScanView(List<Fridge.Change> changes, String comment) {}

    public record ItemInput(@NotBlank @Size(max = 100) String name,
            @DecimalMin("0") @DecimalMax("100000") Double qty, @NotNull Fridge.Unit unit,
            @DecimalMin("1") @DecimalMax("5000") Double gramsPerUnit, LocalDate expires) {}

    public record ChangeInput(@NotNull Fridge.Kind kind, UUID id, @Size(max = 100) String name,
            @DecimalMin("0") @DecimalMax("100000") Double qty, Fridge.Unit unit,
            @DecimalMin("1") @DecimalMax("5000") Double gramsPerUnit, LocalDate expires, boolean approx) {}

    public record ApplyInput(@NotNull @Size(max = 200) List<@Valid ChangeInput> changes) {}

    private final FridgeRepository repo;
    private final FridgeAi ai;
    private final AiUsage usage;
    private final PlanRepository plans;
    private final ProfileRepository profiles;
    private final NyamProperties props;

    public FridgeController(FridgeRepository repo, FridgeAi ai, AiUsage usage, PlanRepository plans,
            ProfileRepository profiles, NyamProperties props) {
        this.repo = repo;
        this.ai = ai;
        this.usage = usage;
        this.plans = plans;
        this.profiles = profiles;
        this.props = props;
    }

    @GetMapping("/api/fridge")
    public FridgeView fridge(@AuthenticationPrincipal AuthUser user) {
        return view(user.familyId());
    }

    @PostMapping("/api/fridge")
    public FridgeView add(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody ItemInput in) {
        repo.insert(user.familyId(), in.name(), qty(in.qty()), in.unit(), perUnit(in.unit(), in.gramsPerUnit()),
                in.expires(), false);
        return view(user.familyId());
    }

    @PutMapping("/api/fridge/{id}")
    public FridgeView edit(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @Valid @RequestBody ItemInput in) {
        var old = repo.item(user.familyId(), id).orElseThrow(ApiException::notFound);
        boolean approx = old.approx() && java.util.Objects.equals(old.expires(), in.expires());
        repo.update(user.familyId(), id, in.name(), qty(in.qty()), in.unit(), perUnit(in.unit(), in.gramsPerUnit()),
                in.expires(), approx);
        return view(user.familyId());
    }

    @DeleteMapping("/api/fridge/{id}")
    public FridgeView delete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        repo.delete(user.familyId(), id);
        return view(user.familyId());
    }

    /** Photos of shelves → proposed changes to the list; nothing is saved until the person applies them. */
    @PostMapping("/api/fridge/scan")
    public ScanView scan(@AuthenticationPrincipal AuthUser user,
            @RequestParam(required = false) List<MultipartFile> photo)
            throws IOException {
        requireAi();
        var images = images(photo);
        if (images.isEmpty()) {
            throw ApiException.bad("no_photo");
        }
        var items = repo.items(user.familyId());
        String question = (items.isEmpty() ? "Список пока пуст.\n" : "Уже в списке:\n" + Fridge.lines(items, today()))
                + "Что на фото?";
        FridgeAi.Scan r = usage.as(user.id(), "fridge_scan", () -> ai.scan(images, question));
        if (r.offTopic()) {
            usage.offTopic(user.id(), "fridge_scan");
            return new ScanView(List.of(), blankToNull(r.comment()));
        }
        return new ScanView(Fridge.diff(items, seen(items, r.items()), today()), blankToNull(r.comment()));
    }

    static List<Fridge.Seen> seen(List<Fridge.Item> items, List<FridgeAi.SeenItem> found) {
        List<Fridge.Seen> out = new ArrayList<>();
        for (var s : found == null ? List.<FridgeAi.SeenItem>of() : found) {
            if (s == null || blank(s.name())) {
                continue;
            }
            Fridge.Unit unit = s.unit() == null ? Fridge.Unit.g : s.unit();
            out.add(new Fridge.Seen(Fridge.ref(items, s.ref()), s.name().strip(),
                    s.qty() > 0 ? Math.round(s.qty() * 10) / 10.0 : null, unit,
                    unit == Fridge.Unit.pcs && s.gramsPerUnit() > 0 ? (double) Math.round(s.gramsPerUnit()) : null,
                    s.expiresInDays() >= 0 && s.expiresInDays() <= 730 ? s.expiresInDays() : null));
        }
        return out;
    }

    /** The ticked changes from a scan. */
    @PostMapping("/api/fridge/apply")
    @Transactional
    public FridgeView apply(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody ApplyInput in) {
        UUID family = user.familyId();
        for (var c : in.changes()) {
            switch (c.kind()) {
                case ADD -> {
                    if (blank(c.name()) || c.unit() == null) {
                        throw ApiException.bad("invalid");
                    }
                    repo.insert(family, c.name(), qty(c.qty()), c.unit(), perUnit(c.unit(), c.gramsPerUnit()),
                            c.expires(), c.approx() && c.expires() != null);
                }
                case UPDATE -> {
                    var old = repo.item(family, c.id() == null ? new UUID(0, 0) : c.id()).orElse(null);
                    if (old == null) {
                        continue;
                    }
                    Fridge.Unit unit = c.unit() == null ? old.unit() : c.unit();
                    repo.update(family, old.id(), old.name(), qty(c.qty()), unit,
                            perUnit(unit, c.gramsPerUnit() != null ? c.gramsPerUnit() : old.gramsPerUnit()),
                            c.expires(), c.approx() && c.expires() != null);
                }
                case GONE -> {
                    if (c.id() != null) {
                        repo.delete(family, c.id());
                    }
                }
            }
        }
        return view(family);
    }

    /** 2–3 dishes from the fridge, made again only when the fridge changes. */
    @GetMapping("/api/fridge/ideas")
    public IdeasView ideas(@AuthenticationPrincipal AuthUser user) {
        var items = repo.items(user.familyId());
        if (items.isEmpty() || !ai.enabled()) {
            return new IdeasView(List.of());
        }
        String version = Fridge.version(items);
        var cached = repo.ideas(user.familyId(), version);
        if (cached.isPresent()) {
            return new IdeasView(cached.get());
        }
        try {
            String question = "Дома есть:\n" + Fridge.lines(items, today()) + people(user);
            FridgeAi.Ideas r = usage.as(user.id(), "fridge_ideas", () -> ai.ideas(question));
            List<FridgeRepository.Idea> ideas = (r.ideas() == null ? List.<FridgeAi.Idea>of() : r.ideas()).stream()
                    .filter(i -> i != null && !blank(i.name())).limit(3)
                    .map(i -> new FridgeRepository.Idea(i.name().strip(), blankToNull(i.why()))).toList();
            repo.saveIdeas(user.familyId(), version, ideas);
            return new IdeasView(ideas);
        } catch (RuntimeException e) {
            log.warn("Fridge ideas failed", e);
            return new IdeasView(List.of());
        }
    }

    private String people(AuthUser user) {
        var s = new StringBuilder();
        for (Profile p : profiles.findAll(user.familyId())) {
            var prefs = plans.prefs(p.id());
            if (!prefs.dislikes().isBlank()) {
                s.append(p.name()).append(" не ест / аллергия: ").append(prefs.dislikes()).append(".\n");
            }
            if (!prefs.likes().isBlank()) {
                s.append(p.name()).append(" любит: ").append(prefs.likes()).append(".\n");
            }
        }
        var often = plans.frequent(user.familyId(), today().minusDays(30), 20);
        if (!often.isEmpty()) {
            s.append("Часто едят: ").append(String.join(", ", often)).append(".\n");
        }
        return s.toString();
    }

    private FridgeView view(UUID familyId) {
        LocalDate today = today();
        var items = repo.items(familyId);
        return new FridgeView(items.stream().map(i -> new ItemView(i.id(), i.name(), i.qty(), i.unit(),
                i.gramsPerUnit(), i.expires(), i.approx(),
                i.expires() == null ? null : ChronoUnit.DAYS.between(today, i.expires()))).toList(),
                Fridge.soon(items, today));
    }

    private static Double qty(Double q) {
        return q == null || q <= 0 ? null : Math.round(q * 10) / 10.0;
    }

    private static Double perUnit(Fridge.Unit unit, Double g) {
        return unit == Fridge.Unit.pcs ? g : null;
    }

    private List<FoodRecognizer.Image> images(List<MultipartFile> photo) throws IOException {
        List<MultipartFile> files = photo == null ? List.of() : photo.stream().filter(f -> !f.isEmpty()).toList();
        if (files.size() > MAX_PHOTOS) {
            throw ApiException.bad("too_many_photos");
        }
        List<FoodRecognizer.Image> out = new ArrayList<>();
        for (MultipartFile f : files) {
            if (f.getContentType() == null || !IMAGE_TYPES.contains(f.getContentType())) {
                throw ApiException.bad("unsupported_image");
            }
            out.add(new FoodRecognizer.Image(f.getBytes(), f.getContentType()));
        }
        return out;
    }

    private void requireAi() {
        if (!ai.enabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ai_disabled");
        }
    }

    private LocalDate today() {
        return LocalDate.now(props.zone());
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String blankToNull(String s) {
        return blank(s) ? null : s.strip();
    }
}
