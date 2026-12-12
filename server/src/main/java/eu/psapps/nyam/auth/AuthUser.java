package eu.psapps.nyam.auth;

import java.util.UUID;

/** The signed-in user of a request (the principal). */
/** {@code familyId}: the family the person belongs to; {@code owner}: runs the server (AI settings, families). */
public record AuthUser(UUID id, String login, String name, Role role, UUID tokenId, UUID familyId, boolean owner) {

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }
}
