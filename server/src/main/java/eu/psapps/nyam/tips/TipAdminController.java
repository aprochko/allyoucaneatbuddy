package eu.psapps.nyam.tips;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.common.ApiException;
import java.util.Map;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** An admin can write the hourly advice now instead of waiting for the hour. */
@RestController
public class TipAdminController {

    private final TipAdvisor advisor;

    public TipAdminController(TipAdvisor advisor) {
        this.advisor = advisor;
    }

    @PostMapping("/api/admin/tips/run")
    public Map<String, Integer> run(@AuthenticationPrincipal AuthUser user) {
        if (!user.isAdmin()) {
            throw ApiException.forbidden();
        }
        return Map.of("profiles", advisor.runNow());
    }
}
