package eu.psapps.nyam.ai;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.common.ApiException;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Admins choose the Claude model in the app. */
@RestController
public class AiAdminController {

    /** {@code model}: in use now; {@code configured}: the server's NYAM_AI_MODEL; {@code chosen}: whether an
     * admin chose one. */
    public record AiSettings(String model, String configured, boolean chosen, List<String> choices) {}

    /** {@code model} null: back to the server's configuration. */
    public record ModelInput(String model) {}

    private final AiModel models;

    public AiAdminController(AiModel models) {
        this.models = models;
    }

    @GetMapping("/api/admin/ai")
    public AiSettings get(@AuthenticationPrincipal AuthUser user) {
        admin(user);
        return view();
    }

    @PutMapping("/api/admin/ai")
    public AiSettings put(@AuthenticationPrincipal AuthUser user, @RequestBody ModelInput in) {
        admin(user);
        if (in.model() != null && !AiModel.CHOICES.contains(in.model())) {
            throw ApiException.bad("unknown_model");
        }
        models.choose(in.model(), user.id());
        return view();
    }

    private AiSettings view() {
        String current = models.current();
        return new AiSettings(current, models.configured(), models.chosen(), AiModel.CHOICES);
    }

    private static void admin(AuthUser user) {
        if (!user.isAdmin()) {
            throw ApiException.forbidden();
        }
    }
}
