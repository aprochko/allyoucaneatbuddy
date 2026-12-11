package eu.psapps.nyam.profile;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.common.ApiException;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * A family app: everyone may see every profile; a parent (admin) edits all of them, a member only the profile
 * linked to their own account.
 */
@Component
public class ProfileAccess {

    private final ProfileRepository profiles;

    public ProfileAccess(ProfileRepository profiles) {
        this.profiles = profiles;
    }

    public Profile read(UUID id) {
        return profiles.findById(id).orElseThrow(ApiException::notFound);
    }

    public Profile write(AuthUser user, UUID id) {
        Profile p = read(id);
        if (!user.isAdmin() && !user.id().equals(p.userId())) {
            throw ApiException.forbidden();
        }
        return p;
    }
}
