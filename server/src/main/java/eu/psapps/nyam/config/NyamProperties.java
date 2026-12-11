package eu.psapps.nyam.config;

import java.time.Duration;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("nyam")
public record NyamProperties(ZoneId zone, Auth auth, Admin admin) {

    public record Auth(Duration tokenTtl, boolean secureCookie) {}

    public record Admin(String login, String password, String name) {}
}
