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
    private final AiUsage usage;

    public AiAdminController(AiModel models, AiUsage usage) {
        this.models = models;
        this.usage = usage;
    }

    /** Requests, tokens, approximate cost and off-topic requests per person over the last {@code days} days. */
    @GetMapping("/api/admin/ai/usage")
    public AiUsage.Report usage(@AuthenticationPrincipal AuthUser user,
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "30") int days) {
        admin(user);
        if (days < 1 || days > 366) {
            throw ApiException.bad("days_range");
        }
        return usage.report(days);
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
