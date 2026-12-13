package eu.psapps.nyam.fridge;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The fridge for the rest of the app: the planner reads it and writes a cooked dish off it, the assistant reads it. */
@Service
public class FridgeService {

    private final FridgeRepository repo;

    public FridgeService(FridgeRepository repo) {
        this.repo = repo;
    }

    public List<Fridge.Item> items(UUID familyId) {
        return repo.items(familyId);
    }

    /** Takes a cooked dish's ingredients off the fridge; returns the names that ran out. */
    @Transactional
    public List<String> cook(UUID familyId, List<Fridge.Use> uses) {
        if (uses.isEmpty()) {
            return List.of();
        }
        List<Fridge.Item> before = repo.items(familyId);
        if (before.isEmpty()) {
            return List.of();
        }
        var r = Fridge.cook(before, uses);
        Map<UUID, Fridge.Item> left = r.left().stream().collect(Collectors.toMap(Fridge.Item::id, Function.identity()));
        for (Fridge.Item b : before) {
            Fridge.Item a = left.get(b.id());
            if (a == null) {
                repo.delete(familyId, b.id());
            } else if (a.qty() != null && !a.qty().equals(b.qty())) {
                repo.setQty(b.id(), a.qty());
            }
        }
        return r.gone();
    }

    /** For a prompt: the list with refs, or null when the fridge is empty. */
    public String describe(UUID familyId, LocalDate today) {
        var items = repo.items(familyId);
        return items.isEmpty() ? null : Fridge.lines(items, today);
    }
}
