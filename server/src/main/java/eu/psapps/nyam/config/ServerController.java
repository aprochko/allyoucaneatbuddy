package eu.psapps.nyam.config;

import java.util.Map;
import org.springframework.boot.info.BuildProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ServerController {

    private final String version;

    public ServerController(org.springframework.beans.factory.ObjectProvider<BuildProperties> build) {
        BuildProperties b = build.getIfAvailable();
        this.version = b == null ? "dev" : b.getVersion();
    }

    @GetMapping("/api/server")
    public Map<String, String> server() {
        return Map.of("name", "All You Can Eat Buddy", "version", version);
    }
}
