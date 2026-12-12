package eu.psapps.nyam.mcp;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.common.ApiException;
import jakarta.validation.Valid;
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

/** The signed-in person's tokens for assistants (Settings → «Ассистенты»). */
@RestController
public class McpTokenController {

    public record TokenInput(@Size(max = 80) String label) {}

    /** {@code token}: shown once; {@code url}: the address with the token in it, for forms without a header field. */
    public record Issued(String token, String path) {}

    private final McpTokens tokens;

    public McpTokenController(McpTokens tokens) {
        this.tokens = tokens;
    }

    @GetMapping("/api/mcp-tokens")
    public List<McpTokens.Token> list(@AuthenticationPrincipal AuthUser user) {
        return tokens.list(user.id());
    }

    @PostMapping("/api/mcp-tokens")
    @ResponseStatus(HttpStatus.CREATED)
    public Issued issue(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody TokenInput in) {
        if (tokens.list(user.id()).size() >= 10) {
            throw ApiException.bad("too_many_tokens");
        }
        String label = in.label() == null || in.label().isBlank() ? "Ассистент" : in.label().strip();
        String token = tokens.issue(user.id(), label);
        return new Issued(token, "/mcp/" + token);
    }

    /** What the assistant sees: {@code family} — the whole family; else only the person's own profile. */
    public record Scope(boolean family) {}

    @GetMapping("/api/mcp-scope")
    public Scope scope(@AuthenticationPrincipal AuthUser user) {
        return new Scope(tokens.family(user.id()));
    }

    @org.springframework.web.bind.annotation.PutMapping("/api/mcp-scope")
    public Scope setScope(@AuthenticationPrincipal AuthUser user, @RequestBody Scope in) {
        tokens.setFamily(user.id(), in.family());
        return in;
    }

    @DeleteMapping("/api/mcp-tokens/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        if (!tokens.revoke(user.id(), id)) {
            throw ApiException.notFound();
        }
    }
}
