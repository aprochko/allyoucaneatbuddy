package eu.psapps.nyam.auth;

import java.util.UUID;

import eu.psapps.nyam.config.NyamProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** First start: creates the admin from NYAM_ADMIN_* when there are no users yet. */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final NyamProperties props;
    private final FamilyRepository families;

    public AdminBootstrap(UserRepository users, PasswordEncoder encoder, NyamProperties props,
            FamilyRepository families) {
        this.families = families;
        this.users = users;
        this.encoder = encoder;
        this.props = props;
    }

    @Override
    public void run(ApplicationArguments args) {
        var admin = props.admin();
        if (users.any() || admin.password() == null || admin.password().isBlank()) {
            return;
        }
        UUID family = families.create("Семья");
        UUID id = users.create(admin.login(), encoder.encode(admin.password()), admin.name(), Role.ADMIN, family);
        users.setOwner(id, true);
        log.info("Created admin user '{}'", admin.login());
    }
}
