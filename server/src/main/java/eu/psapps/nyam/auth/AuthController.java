package eu.psapps.nyam.auth;

import eu.psapps.nyam.common.ApiException;
import eu.psapps.nyam.config.NyamProperties;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import eu.psapps.nyam.profile.ProfileRepository;
import java.time.Duration;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    public record LoginRequest(@NotBlank String login, @NotBlank String password, String device) {}

    /** {@code token} is for the Android app; the web app uses the cookie and ignores it. */
    public record Session(String token, Me user) {}

    /** {@code profileId}: the signed-in person's own profile; null until they have told the app about themselves. */
    public record Me(UUID id, String login, String name, Role role, UUID profileId) {}

    public record PasswordChange(@NotBlank String current, @NotBlank @Size(min = 8, max = 200) String next) {}

    private final UserRepository users;
    private final TokenService tokens;
    private final PasswordEncoder encoder;
    private final LoginThrottle throttle;
    private final NyamProperties props;
    private final ProfileRepository profiles;

    public AuthController(UserRepository users, TokenService tokens, PasswordEncoder encoder, LoginThrottle throttle,
            NyamProperties props, ProfileRepository profiles) {
        this.profiles = profiles;
        this.users = users;
        this.tokens = tokens;
        this.encoder = encoder;
        this.throttle = throttle;
        this.props = props;
    }

    @PostMapping("/login")
    public Session login(@Valid @RequestBody LoginRequest req, HttpServletResponse response) {
        String key = req.login().strip().toLowerCase();
        if (!throttle.allowed(key)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "too_many_attempts");
        }
        var user = users.findByLogin(req.login().strip())
                .filter(u -> encoder.matches(req.password(), u.passwordHash()))
                .orElseThrow(() -> {
                    throttle.failed(key);
                    return new ApiException(HttpStatus.UNAUTHORIZED, "bad_credentials");
                });
        throttle.succeeded(key);
        String token = tokens.issue(user.id(), req.device());
        response.addHeader(HttpHeaders.SET_COOKIE, cookie(token, props.auth().tokenTtl()).toString());
        return new Session(token, me(user.id(), user.login(), user.displayName(), user.role()));
    }

    @PostMapping("/logout")
    public void logout(@AuthenticationPrincipal AuthUser user, HttpServletResponse response) {
        if (user != null) {
            tokens.revoke(user.tokenId());
        }
        response.addHeader(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO).toString());
    }

    @GetMapping("/me")
    public Me me(@AuthenticationPrincipal AuthUser user) {
        var u = users.findById(user.id()).orElseThrow(ApiException::notFound);
        return me(u.id(), u.login(), u.displayName(), u.role());
    }

    private Me me(UUID id, String login, String name, Role role) {
        return new Me(id, login, name, role, profiles.findByUser(id).map(p -> p.id()).orElse(null));
    }

    @PostMapping("/password")
    public void changePassword(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody PasswordChange req) {
        var u = users.findById(user.id()).orElseThrow(ApiException::notFound);
        if (!encoder.matches(req.current(), u.passwordHash())) {
            throw ApiException.bad("bad_password");
        }
        users.setPassword(user.id(), encoder.encode(req.next()));
        tokens.revokeOthers(user.id(), user.tokenId());
    }

    private ResponseCookie cookie(String value, Duration maxAge) {
        return ResponseCookie.from(TokenAuthenticationFilter.COOKIE, value)
                .httpOnly(true).secure(props.auth().secureCookie()).sameSite("Lax").path("/").maxAge(maxAge).build();
    }
}
