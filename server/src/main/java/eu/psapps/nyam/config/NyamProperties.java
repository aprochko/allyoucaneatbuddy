package eu.psapps.nyam.config;

import java.time.Duration;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("nyam")
public record NyamProperties(ZoneId zone, Auth auth, Admin admin, Ai ai) {

    public record Auth(Duration tokenTtl, boolean secureCookie) {}

    public record Admin(String login, String password, String name) {}

    /** Food recognition through the Claude API; off while {@code apiKey} is empty. */
    public record Ai(String apiKey, String model) {

        public boolean enabled() {
            return apiKey != null && !apiKey.isBlank();
        }
    }
}
