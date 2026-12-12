package eu.psapps.nyam.auth;

import eu.psapps.nyam.common.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Family accounts: a parent (admin) creates them; there is no self-registration. */
@RestController
@RequestMapping("/api/admin/users")
public class UserController {

    public record UserView(UUID id, String login, String name, Role role) {}

    public record NewUser(@NotBlank @Pattern(regexp = "[a-zA-Z0-9._-]{2,32}") String login,
            @NotBlank @Size(min = 8, max = 200) String password, @NotBlank @Size(max = 60) String name,
            @NotNull Role role) {}

    public record NewPassword(@NotBlank @Size(min = 8, max = 200) String password) {}

    private final UserRepository users;
    private final PasswordEncoder encoder;

    public UserController(UserRepository users, PasswordEncoder encoder) {
        this.users = users;
        this.encoder = encoder;
    }

    @GetMapping
    public List<UserView> list(@AuthenticationPrincipal AuthUser me) {
        return users.findAll(me.familyId()).stream().map(u -> new UserView(u.id(), u.login(), u.displayName(), u.role())).toList();
    }

    @PostMapping
    public UserView create(@AuthenticationPrincipal AuthUser me, @Valid @RequestBody NewUser req) {
        if (users.findByLogin(req.login()).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "login_taken");
        }
        UUID id = users.create(req.login(), encoder.encode(req.password()), req.name().strip(), req.role(), me.familyId());
        return new UserView(id, req.login(), req.name().strip(), req.role());
    }

    @PostMapping("/{id}/password")
    public void resetPassword(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id,
            @Valid @RequestBody NewPassword req) {
        users.findById(id).filter(u -> u.familyId().equals(me.familyId())).orElseThrow(ApiException::notFound);
        users.setPassword(id, encoder.encode(req.password()));
    }

    @DeleteMapping("/{id}")
    public void delete(@AuthenticationPrincipal AuthUser me, @PathVariable UUID id) {
        if (me.id().equals(id)) {
            throw ApiException.bad("cannot_delete_self");
        }
        users.findById(id).filter(u -> u.familyId().equals(me.familyId())).orElseThrow(ApiException::notFound);
        users.delete(id);
    }
}
