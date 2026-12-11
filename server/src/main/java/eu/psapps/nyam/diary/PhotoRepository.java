package eu.psapps.nyam.diary;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Meal photos: uploaded for recognition, linked to the entry once it is saved. */
@Repository
public class PhotoRepository {

    public record Photo(UUID id, UUID entryId, UUID createdBy, String mediaType, byte[] data) {}

    private final JdbcClient jdbc;

    public PhotoRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public UUID insert(UUID userId, String mediaType, byte[] data) {
        // photos nobody saved an entry with go after a day
        jdbc.sql("DELETE FROM meal_photos WHERE entry_id IS NULL AND created_at < now() - interval '1 day'").update();
        return jdbc.sql("INSERT INTO meal_photos (created_by, media_type, data) VALUES (?, ?, ?) RETURNING id")
                .params(userId, mediaType, data).query(UUID.class).single();
    }

    public Optional<Photo> find(UUID id) {
        return jdbc.sql("SELECT id, entry_id, created_by, media_type, data FROM meal_photos WHERE id = ?").param(id)
                .query((rs, i) -> new Photo(rs.getObject("id", UUID.class), rs.getObject("entry_id", UUID.class),
                        rs.getObject("created_by", UUID.class), rs.getString("media_type"), rs.getBytes("data")))
                .optional();
    }

    /** Links the user's own not yet linked photos to the entry; others are ignored. */
    public void link(UUID entryId, UUID userId, Collection<UUID> ids) {
        for (UUID id : ids) {
            jdbc.sql("UPDATE meal_photos SET entry_id = ? WHERE id = ? AND entry_id IS NULL AND created_by = ?")
                    .params(entryId, id, userId).update();
        }
    }
}
