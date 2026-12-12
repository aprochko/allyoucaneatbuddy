package eu.psapps.nyam.auth;

import eu.psapps.nyam.common.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The server's owner keeps several families apart: each new family starts with its parent (admin), who then adds the
 * rest of it as usual. Families see nothing of each other.
 */
@RestController
public class FamilyController {

    public record NewFamily(@NotBlank @Size(max = 60) String name, @NotBlank @Size(max = 60) String adminName,
            @NotBlank @Pattern(regexp = "[a-zA-Z0-9._-]{2,32}") String login,
            @NotBlank @Size(min = 8, max = 200) String password) {}

    public record Rename(@NotBlank @Size(max = 60) String name) {}

    private final FamilyRepository families;
    private final UserRepository users;
    private final PasswordEncoder encoder;

    public FamilyController(FamilyRepository families, UserRepository users, PasswordEncoder encoder) {
        this.families = families;
        this.users = users;
        this.encoder = encoder;
    }

    @GetMapping("/api/admin/families")
    public List<FamilyRepository.Family> list(@AuthenticationPrincipal AuthUser user) {
        owner(user);
        return families.findAll();
    }

    @PostMapping("/api/admin/families")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public FamilyRepository.Family create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody NewFamily in) {
        owner(user);
        if (users.findByLogin(in.login().strip()).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "login_taken");
        }
        UUID id = families.create(in.name().strip());
        users.create(in.login().strip(), encoder.encode(in.password()), in.adminName().strip(), Role.ADMIN, id);
        return families.findAll().stream().filter(f -> f.id().equals(id)).findFirst().orElseThrow();
    }

    /** A family's admin may rename their own family; the owner any. */
    @PutMapping("/api/admin/families/{id}")
    public void rename(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @Valid @RequestBody Rename in) {
        if (!user.owner() && !id.equals(user.familyId())) {
            throw ApiException.forbidden();
        }
        if (!families.rename(id, in.name().strip())) {
            throw ApiException.notFound();
        }
    }

    @DeleteMapping("/api/admin/families/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        owner(user);
        if (id.equals(user.familyId())) {
            throw ApiException.bad("cannot_delete_own_family");
        }
        if (!families.delete(id)) {
            throw ApiException.notFound();
        }
    }

    private static void owner(AuthUser user) {
        if (!user.owner()) {
            throw ApiException.forbidden();
        }
    }
}
