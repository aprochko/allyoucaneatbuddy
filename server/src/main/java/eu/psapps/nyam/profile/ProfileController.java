package eu.psapps.nyam.profile;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.auth.Role;
import eu.psapps.nyam.auth.TokenService;
import eu.psapps.nyam.auth.UserRepository;
import eu.psapps.nyam.common.ApiException;
import eu.psapps.nyam.config.NyamProperties;
import eu.psapps.nyam.nutrition.DailyTargets;
import eu.psapps.nyam.nutrition.Goal;
import eu.psapps.nyam.nutrition.Sex;
import eu.psapps.nyam.goal.GoalController;
import eu.psapps.nyam.goal.GoalRepository;
import eu.psapps.nyam.goal.TargetService;
import eu.psapps.nyam.nutrition.Pace;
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
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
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

    /**
     * A family member. {@code login} is set when they can sign in themselves; {@code parent}: they manage the family.
     * {@code me}: this is the signed-in person.
     */
    public record ProfileView(UUID id, String name, Sex sex, LocalDate birthDate, int age, double heightCm,
            double weightKg, double basePal, Goal goal, Double exerciseFactor, Profile.TeenView teenView, String color,
            boolean teen, boolean editable, boolean me, String login, boolean parent) {}

    /** The profile's own fields; the goal is answered separately (GoalController) and kept per period. */

    /** {@code self}: the signed-in person describes themselves (first start); otherwise a parent adds someone. */
    public record ProfileInput(
            boolean self,
            @NotBlank @Size(max = 60) String name,
            @NotNull Sex sex,
            @NotNull @Past LocalDate birthDate,
            @DecimalMin("80") @DecimalMax("250") double heightCm,
            @DecimalMin("20") @DecimalMax("300") double weightKg,
            @DecimalMin("1.1") @DecimalMax("2.5") double basePal,
            @Valid GoalController.GoalInput goal,
            @DecimalMin("0") @DecimalMax("1") Double exerciseFactor,
            Profile.TeenView teenView,
            @Pattern(regexp = "#[0-9a-fA-F]{6}") String color) {

        Profile toProfile(UUID id, UUID userId) {
            return new Profile(id, userId, name.strip(), sex, birthDate, heightCm, weightKg, basePal,
                    goal == null ? Goal.MAINTAIN : goal.goal(),
                    exerciseFactor, teenView == null ? Profile.TeenView.FULL : teenView, color);
        }
    }

    /** Lets a member sign in: a new login, or a new password and role for the existing one. */
    public record AccessInput(@Pattern(regexp = "[a-zA-Z0-9._-]{2,32}") String login,
            @Size(min = 6, max = 200) String password, boolean parent) {}

    private final ProfileRepository profiles;
    private final ProfileAccess access;
    private final NyamProperties props;
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final TokenService tokens;
    private final GoalRepository goals;
    private final TargetService targets;

    public ProfileController(ProfileRepository profiles, ProfileAccess access, NyamProperties props,
            UserRepository users, PasswordEncoder encoder, TokenService tokens, GoalRepository goals,
            TargetService targets) {
        this.goals = goals;
        this.targets = targets;
        this.profiles = profiles;
        this.access = access;
        this.props = props;
        this.users = users;
        this.encoder = encoder;
        this.tokens = tokens;
    }

    @GetMapping
    public List<ProfileView> list(@AuthenticationPrincipal AuthUser user) {
        LocalDate today = LocalDate.now(props.zone());
        var byId = users.findAll(user.familyId()).stream().collect(Collectors.toMap(UserRepository.User::id, Function.identity()));
        return profiles.findAll(user.familyId()).stream().map(p -> view(p, user, today, byId)).toList();
    }

    @GetMapping("/{id}")
    public ProfileView get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        Profile p = access.read(user, id);
        var linked = p.userId() == null ? Map.<UUID, UserRepository.User>of()
                : users.findById(p.userId()).map(u -> Map.of(u.id(), u)).orElse(Map.of());
        return view(p, user, LocalDate.now(props.zone()), linked);
    }

    @PostMapping
    @Transactional
    public ProfileView create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody ProfileInput in) {
        UUID userId = null;
        if (in.self()) {
            if (profiles.findByUser(user.id()).isPresent()) {
                throw new ApiException(HttpStatus.CONFLICT, "profile_exists");
            }
            userId = user.id();
            users.setDisplayName(user.id(), in.name().strip());
        } else if (!user.isAdmin()) {
            throw ApiException.forbidden();
        }
        UUID id = profiles.insert(in.toProfile(null, userId), user.familyId());
        LocalDate today = LocalDate.now(props.zone());
        var g = in.goal() == null ? new GoalController.GoalInput(Goal.MAINTAIN, null, null, null, null) : in.goal();
        goals.save(id, today, g.goal(), g.pace() == null ? Pace.NORMAL : g.pace(),
                g.goal() == Goal.MAINTAIN ? null : g.targetWeightKg(), g.focus() == null ? Set.of() : g.focus(),
                null, user.id());
        goals.recordWeight(id, today, in.weightKg());
        return get(user, id);
    }

    @PutMapping("/{id}")
    @Transactional
    public ProfileView update(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @Valid @RequestBody ProfileInput in) {
        Profile old = access.write(user, id);
        // The goal is not part of this form: it changes only through the questionnaire (a new period).
        Profile next = new Profile(id, old.userId(), in.name().strip(), in.sex(), in.birthDate(), in.heightCm(),
                in.weightKg(), in.basePal(), old.goal(), in.exerciseFactor(),
                in.teenView() == null ? old.teenView() : in.teenView(), in.color());
        if (!user.isAdmin()) {
            next = new Profile(id, old.userId(), next.name(), next.sex(), next.birthDate(), next.heightCm(),
                    next.weightKg(), next.basePal(), next.goal(), next.exerciseFactor(), old.teenView(), next.color());
        }
        profiles.update(next);
        if (next.weightKg() != old.weightKg()) {
            goals.recordWeight(id, LocalDate.now(props.zone()), next.weightKg());
        }
        if (old.userId() != null) {
            users.setDisplayName(old.userId(), next.name());
        }
        return get(user, id);
    }

    @DeleteMapping("/{id}")
    @Transactional
    public void delete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        Profile p = parentOnly(user, id);
        if (user.id().equals(p.userId())) {
            throw ApiException.bad("cannot_delete_self");
        }
        profiles.delete(id);
        if (p.userId() != null) {
            users.delete(p.userId());
        }
    }

    /** Gives a member their own sign-in, or changes its password and role. */
    @PutMapping("/{id}/access")
    @Transactional
    public ProfileView setAccess(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @Valid @RequestBody AccessInput in) {
        Profile p = parentOnly(user, id);
        Role role = in.parent() ? Role.ADMIN : Role.MEMBER;
        if (p.userId() == null) {
            if (in.login() == null || in.password() == null) {
                throw ApiException.bad("login_and_password_required");
            }
            if (users.findByLogin(in.login()).isPresent()) {
                throw new ApiException(HttpStatus.CONFLICT, "login_taken");
            }
            profiles.setUser(id, users.create(in.login(), encoder.encode(in.password()), p.name(), role,
                    user.familyId()));
        } else {
            if (user.id().equals(p.userId()) && !in.parent()) {
                throw ApiException.bad("cannot_demote_self");
            }
            if (in.password() != null) {
                users.setPassword(p.userId(), encoder.encode(in.password()));
                tokens.revokeAll(p.userId());
            }
            users.setRole(p.userId(), role);
        }
        return get(user, id);
    }

    /** Takes the sign-in away; the member and their diary stay. */
    @DeleteMapping("/{id}/access")
    @Transactional
    public ProfileView removeAccess(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        Profile p = parentOnly(user, id);
        if (p.userId() != null) {
            if (user.id().equals(p.userId())) {
                throw ApiException.bad("cannot_delete_self");
            }
            profiles.setUser(id, null);
            users.delete(p.userId());
        }
        return get(user, id);
    }

    @GetMapping("/{id}/targets")
    public DailyTargets targets(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @RequestParam(required = false) LocalDate day) {
        Profile p = access.read(user, id);
        return targets.on(p, day == null ? LocalDate.now(props.zone()) : day);
    }

    private Profile parentOnly(AuthUser user, UUID id) {
        if (!user.isAdmin()) {
            throw ApiException.forbidden();
        }
        return access.read(user, id);
    }

    private static ProfileView view(Profile p, AuthUser user, LocalDate today, Map<UUID, UserRepository.User> users) {
        int age = p.ageOn(today);
        var u = p.userId() == null ? null : users.get(p.userId());
        boolean me = user.id().equals(p.userId());
        return new ProfileView(p.id(), p.name(), p.sex(), p.birthDate(), age, p.heightCm(), p.weightKg(),
                p.basePal(), p.goal(), p.exerciseFactor(), p.teenView(), p.color(), age < 18,
                user.isAdmin() || me, me, u == null ? null : u.login(), u != null && u.role() == Role.ADMIN);
    }
}
