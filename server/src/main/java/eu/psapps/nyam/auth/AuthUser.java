package eu.psapps.nyam.auth;

import java.util.UUID;

/** The signed-in user of a request (the principal). */
public record AuthUser(UUID id, String login, String name, Role role, UUID tokenId) {

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }
}
