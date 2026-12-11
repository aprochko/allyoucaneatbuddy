package eu.psapps.nyam.profile;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.common.ApiException;
import eu.psapps.nyam.config.NyamProperties;
import eu.psapps.nyam.nutrition.DailyTargets;
import eu.psapps.nyam.nutrition.Goal;
import eu.psapps.nyam.nutrition.Sex;
import eu.psapps.nyam.nutrition.TargetCalculator;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/profiles")
public class ProfileController {

    public record ProfileView(UUID id, UUID userId, String name, Sex sex, LocalDate birthDate, int age, double heightCm,
            double weightKg, double basePal, Goal goal, Double exerciseFactor, Profile.TeenView teenView, String color,
            boolean teen, boolean editable) {}

    public record ProfileInput(
            UUID userId,
            @NotBlank @Size(max = 60) String name,
            @NotNull Sex sex,
            @NotNull @Past LocalDate birthDate,
            @DecimalMin("80") @DecimalMax("250") double heightCm,
            @DecimalMin("20") @DecimalMax("300") double weightKg,
            @DecimalMin("1.1") @DecimalMax("2.5") double basePal,
            @NotNull Goal goal,
            @DecimalMin("0") @DecimalMax("1") Double exerciseFactor,
            Profile.TeenView teenView,
            @Pattern(regexp = "#[0-9a-fA-F]{6}") String color) {

        Profile toProfile(UUID id) {
            return new Profile(id, userId, name.strip(), sex, birthDate, heightCm, weightKg, basePal, goal,
                    exerciseFactor, teenView == null ? Profile.TeenView.FULL : teenView, color);
        }
    }

    private final ProfileRepository profiles;
    private final ProfileAccess access;
    private final NyamProperties props;

    public ProfileController(ProfileRepository profiles, ProfileAccess access, NyamProperties props) {
        this.profiles = profiles;
        this.access = access;
        this.props = props;
    }

    @GetMapping
    public List<ProfileView> list(@AuthenticationPrincipal AuthUser user) {
        LocalDate today = LocalDate.now(props.zone());
        return profiles.findAll().stream().map(p -> view(p, user, today)).toList();
    }

    @GetMapping("/{id}")
    public ProfileView get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return view(access.read(id), user, LocalDate.now(props.zone()));
    }

    @PostMapping
    public ProfileView create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody ProfileInput in) {
        // A member may create only their own profile; a parent creates anyone's (children's included).
        if (!user.isAdmin() && !user.id().equals(in.userId())) {
            throw ApiException.forbidden();
        }
        UUID id = profiles.insert(in.toProfile(null));
        return get(user, id);
    }

    @PutMapping("/{id}")
    public ProfileView update(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @Valid @RequestBody ProfileInput in) {
        Profile old = access.write(user, id);
        Profile next = in.toProfile(id);
        if (!user.isAdmin()) {
            next = new Profile(id, old.userId(), next.name(), next.sex(), next.birthDate(), next.heightCm(),
                    next.weightKg(), next.basePal(), next.goal(), next.exerciseFactor(), old.teenView(), next.color());
        }
        profiles.update(next);
        return get(user, id);
    }

    @DeleteMapping("/{id}")
    public void delete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        if (!user.isAdmin()) {
            throw ApiException.forbidden();
        }
        profiles.delete(id);
    }

    @GetMapping("/{id}/targets")
    public DailyTargets targets(@PathVariable UUID id, @RequestParam(required = false) LocalDate day) {
        Profile p = access.read(id);
        return TargetCalculator.compute(p.personOn(day == null ? LocalDate.now(props.zone()) : day));
    }

    private static ProfileView view(Profile p, AuthUser user, LocalDate today) {
        int age = p.ageOn(today);
        return new ProfileView(p.id(), p.userId(), p.name(), p.sex(), p.birthDate(), age, p.heightCm(), p.weightKg(),
                p.basePal(), p.goal(), p.exerciseFactor(), p.teenView(), p.color(), age < 18,
                user.isAdmin() || user.id().equals(p.userId()));
    }
}
