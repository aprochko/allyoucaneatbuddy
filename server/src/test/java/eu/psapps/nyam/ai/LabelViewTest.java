package eu.psapps.nyam.ai;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class LabelViewTest {

    @Test
    void unreadableValuesBecomeEmptyFields() {
        var v = AiController.view(new Label(true, "Творог 5%", " ", 121.04, 17, 5, 1.8, -1, -1, 0.1, ""));
        assertThat(v.found()).isTrue();
        assertThat(v.brand()).isNull();
        assertThat(v.kcal()).isEqualTo(121.0);
        assertThat(v.sugar()).isNull();
        assertThat(v.comment()).isNull();
    }

    @Test
    void noEnergyMeansNotFound() {
        var v = AiController.view(new Label(true, "Чай", "", -1, -1, -1, -1, -1, -1, -1, "Сфотографируй таблицу"));
        assertThat(v.found()).isFalse();
        assertThat(v.comment()).isEqualTo("Сфотографируй таблицу");
    }
}
