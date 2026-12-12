package eu.psapps.nyam.diary;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.common.ApiException;
import eu.psapps.nyam.profile.ProfileAccess;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** A profile's own list of meals: «Завтрак», «Обед в школе», «Полдник»… */
@RestController
public class MealSlotController {

    public record SlotInput(
            @Pattern(regexp = "[A-Za-z0-9_-]{1,40}") String key,
            @Size(max = 40) String name,
            LocalTime startsAt) {}

    private final MealSlotRepository slots;
    private final ProfileAccess access;

    public MealSlotController(MealSlotRepository slots, ProfileAccess access) {
        this.slots = slots;
        this.access = access;
    }

    @GetMapping("/api/profiles/{profileId}/meal-slots")
    public List<MealSlot> list(@AuthenticationPrincipal AuthUser user, @PathVariable UUID profileId) {
        access.read(user, profileId);
        return slots.active(profileId);
    }

    @PutMapping("/api/profiles/{profileId}/meal-slots")
    @Transactional
    public List<MealSlot> replace(@AuthenticationPrincipal AuthUser user, @PathVariable UUID profileId,
            @RequestBody @NotEmpty @Size(max = 12) List<@Valid SlotInput> in) {
        access.write(user, profileId);
        if (in == null || in.isEmpty() || in.size() > 12) {
            throw ApiException.bad("meal_slots_count");
        }
        var known = slots.all(profileId).keySet();
        var seen = new HashSet<String>();
        var list = in.stream().map(s -> {
            String name = s.name() == null || s.name().isBlank() ? null : s.name().strip();
            if (s.key() != null && (!known.contains(s.key()) || !seen.add(s.key()))) {
                throw ApiException.bad("unknown_meal");
            }
            if (name == null && (s.key() == null || !MealSlot.standard(s.key()))) {
                throw ApiException.bad("meal_name_required");
            }
            return new MealSlot(s.key(), name, s.startsAt());
        }).toList();
        return slots.replace(profileId, list);
    }
}
