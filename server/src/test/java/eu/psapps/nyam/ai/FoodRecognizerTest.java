package eu.psapps.nyam.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class FoodRecognizerTest {

    private static final List<FoodRecognizer.Image> PHOTO =
            List.of(new FoodRecognizer.Image(new byte[] {1, 2, 3}, "image/jpeg"));

    /** The request is built without a network: schema from the records, fallbacks, image before the question. */
    @Test
    void buildsTheRequest() {
        String ask = AiController.ask(true, List.of(), "без соуса", 1, List.of());
        String all = FoodRecognizer.params("claude-opus-5-5", PHOTO, ask).toString();
        assertTrue(all.contains("kcal100"), all);
        assertTrue(all.contains("server-side-fallback"), all);
        assertTrue(all.indexOf("image/jpeg") < all.indexOf("Пояснение: без соуса"), all);
        assertTrue(all.contains("medium"), all);
        assertTrue(all.contains("Scope (always"), all);
        assertTrue(all.contains("offTopic"), all);
    }

    @Test
    void severalPhotosAreNamed() {
        assertTrue(AiController.ask(true, List.of(), null, 3, List.of()).contains("3 фото"));
    }

    /** Text gets medium effort too; Haiku has no server-side fallback, so none is asked for. */
    @Test
    void textAndHaiku() {
        String text = FoodRecognizer.params("claude-opus-5-5", List.of(), "гречка").toString();
        assertTrue(text.contains("medium"), text);
        String haiku = FoodRecognizer.params("claude-haiku-5-5", List.of(), "гречка").toString();
        assertFalse(haiku.contains("server-side-fallback"), haiku);
    }

    /** A correction carries the earlier messages and the list as it stands, grams included. */
    @Test
    void correctionCarriesTheList() {
        String ask = AiController.ask(true, List.of("ёжик из сыра"), "шпажек было 6", 0,
                List.of(new AiController.Current("Сыр Фетакса", 35), new AiController.Current("Помидоры черри", 50)));
        assertTrue(ask.contains("1. ёжик из сыра"), ask);
        assertTrue(ask.contains("2. шпажек было 6"), ask);
        assertTrue(ask.contains("- Сыр Фетакса, 35 г"), ask);
        assertTrue(ask.contains("полный обновлённый список"), ask);
    }
}
