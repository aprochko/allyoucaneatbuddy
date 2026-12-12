package eu.psapps.nyam.ai;

import eu.psapps.nyam.config.NyamProperties;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Which Claude model the app uses: the one an admin chose in the app, else NYAM_AI_MODEL. Read on every call (one
 * cached value), so a change applies to the next request without a restart.
 */
@Component
public class AiModel {

    /** What the admin can choose from. */
    public static final List<String> CHOICES = List.of("claude-sonnet-5-5", "claude-opus-5-5", "claude-haiku-5-5");

    static final String KEY = "ai_model";

    private final JdbcClient jdbc;
    private final String configured;
    private volatile String chosen;
    private volatile boolean loaded;

    public AiModel(JdbcClient jdbc, NyamProperties props) {
        this.jdbc = jdbc;
        this.configured = props.ai() == null ? null : props.ai().model();
    }

    public String configured() {
        return configured;
    }

    public String current() {
        if (!loaded) {
            chosen = jdbc.sql("SELECT value FROM app_settings WHERE key = ?").param(KEY).query(String.class)
                    .optional().orElse(null);
            loaded = true;
        }
        return chosen != null ? chosen : configured;
    }

    public boolean chosen() {
        current();
        return chosen != null;
    }

    /** {@code model} null: back to the server's configuration. */
    public void choose(String model, UUID by) {
        if (model == null) {
            jdbc.sql("DELETE FROM app_settings WHERE key = ?").param(KEY).update();
        } else {
            jdbc.sql("""
                            INSERT INTO app_settings (key, value, updated_by) VALUES (?, ?, ?)
                            ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_by = EXCLUDED.updated_by,
                                                            updated_at = now()""")
                    .params(KEY, model, by).update();
        }
        chosen = model;
        loaded = true;
    }
}
