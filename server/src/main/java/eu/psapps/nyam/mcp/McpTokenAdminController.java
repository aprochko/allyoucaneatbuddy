package eu.psapps.nyam.mcp;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.auth.UserRepository;
import eu.psapps.nyam.common.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** A family's admins see, make and revoke assistant tokens for everyone in their family. */
@RestController
public class McpTokenAdminController {

    public record AdminTokenInput(@NotNull UUID userId, @Size(max = 80) String label) {}

    private final McpTokens tokens;
    private final UserRepository users;

    public McpTokenAdminController(McpTokens tokens, UserRepository users) {
        this.tokens = tokens;
        this.users = users;
    }

    @GetMapping("/api/admin/mcp-tokens")
    public List<McpTokens.OwnedToken> list(@AuthenticationPrincipal AuthUser user) {
        admin(user);
        return tokens.listAll(user.familyId());
    }

    @PostMapping("/api/admin/mcp-tokens")
    @ResponseStatus(HttpStatus.CREATED)
    public McpTokenController.Issued issue(@AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody AdminTokenInput in) {
        admin(user);
        if (users.findById(in.userId()).filter(u -> u.familyId().equals(user.familyId())).isEmpty()) {
            throw ApiException.notFound();
        }
        if (tokens.list(in.userId()).size() >= 10) {
            throw ApiException.bad("too_many_tokens");
        }
        String label = in.label() == null || in.label().isBlank() ? "Ассистент" : in.label().strip();
        String token = tokens.issue(in.userId(), label);
        return new McpTokenController.Issued(token, "/mcp/" + token);
    }

    @DeleteMapping("/api/admin/mcp-tokens/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        admin(user);
        if (!tokens.revokeAny(user.familyId(), id)) {
            throw ApiException.notFound();
        }
    }

    private static void admin(AuthUser user) {
        if (!user.isAdmin()) {
            throw ApiException.forbidden();
        }
    }
}
