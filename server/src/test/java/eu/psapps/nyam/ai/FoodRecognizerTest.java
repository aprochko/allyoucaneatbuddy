package eu.psapps.nyam.ai;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FoodRecognizerTest {

    /** The request is built without a network: schema from the records, fallbacks, image before the question. */
    @Test
    void buildsTheRequest() {
        var params = FoodRecognizer.params("claude-opus-5-5", new byte[] {1, 2, 3}, "image/jpeg", "без соуса");
        String all = params.toString();
        assertTrue(all.contains("kcal100"), all);
        assertTrue(all.contains("server-side-fallback"), all);
        assertTrue(all.indexOf("image/jpeg") < all.indexOf("Пояснение: без соуса"), all);
        assertTrue(all.contains("medium"), all);
    }

    /** Text gets medium effort too; Haiku has no server-side fallback, so none is asked for. */
    @Test
    void textAndHaiku() {
        String text = FoodRecognizer.params("claude-opus-5-5", null, null, "гречка").toString();
        assertTrue(text.contains("medium"), text);
        String haiku = FoodRecognizer.params("claude-haiku-5-5", null, null, "гречка").toString();
        assertFalse(haiku.contains("server-side-fallback"), haiku);
    }
}
