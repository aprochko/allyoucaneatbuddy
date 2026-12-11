package eu.psapps.nyam.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * {@code Authorization: Bearer <token>} (Android app) or the HttpOnly cookie (web). Cookie requests that change
 * something must carry {@value #CLIENT_HEADER}: other sites cannot add it without a CORS preflight, which this server
 * never grants (CSRF protection, as in pslink).
 */
public class TokenAuthenticationFilter extends OncePerRequestFilter {

    public static final String COOKIE = "nyam_token";
    public static final String CLIENT_HEADER = "X-Nyam-Client";
    private static final Set<String> SAFE = Set.of("GET", "HEAD", "OPTIONS");

    private final TokenService tokens;

    public TokenAuthenticationFilter(TokenService tokens) {
        this.tokens = tokens;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String token = bearer(request);
        boolean fromCookie = false;
        if (token == null) {
            token = cookie(request);
            fromCookie = token != null;
        }
        if (token != null) {
            if (fromCookie && !SAFE.contains(request.getMethod()) && request.getHeader(CLIENT_HEADER) == null) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN, "Missing " + CLIENT_HEADER + " header");
                return;
            }
            tokens.authenticate(token).ifPresent(user -> SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(user, null,
                            List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name())))));
        }
        chain.doFilter(request, response);
    }

    private static String bearer(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        return header != null && header.regionMatches(true, 0, "Bearer ", 0, 7) ? header.substring(7).strip() : null;
    }

    private static String cookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie c : cookies) {
                if (COOKIE.equals(c.getName())) {
                    return c.getValue();
                }
            }
        }
        return null;
    }
}
