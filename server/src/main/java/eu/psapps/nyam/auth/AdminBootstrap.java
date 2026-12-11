package eu.psapps.nyam.auth;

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

    public AdminBootstrap(UserRepository users, PasswordEncoder encoder, NyamProperties props) {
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
        users.create(admin.login(), encoder.encode(admin.password()), admin.name(), Role.ADMIN);
        log.info("Created admin user '{}'", admin.login());
    }
}
