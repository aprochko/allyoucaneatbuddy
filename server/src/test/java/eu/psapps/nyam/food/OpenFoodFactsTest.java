package eu.psapps.nyam.food;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class OpenFoodFactsTest {

    private final JsonMapper json = JsonMapper.builder().build();

    private OpenFoodFacts.Product parse(String body) {
        return OpenFoodFacts.parse(json.readTree(body)).orElse(null);
    }

    @Test
    void takesTheRussianNameAndValuesPer100g() {
        var p = parse("""
                {"status":1,"product":{"product_name":"Tvorog","product_name_ru":"Творог 5%","brands":"Простоквашино, Danone",
                 "nutriments":{"energy-kcal_100g":121,"proteins_100g":17,"fat_100g":5,"carbohydrates_100g":"1,8",
                 "sugars_100g":1.8,"salt_100g":0.1}}}""");
        assertThat(p.name()).isEqualTo("Творог 5%");
        assertThat(p.brand()).isEqualTo("Простоквашино");
        assertThat(p.kcal()).isEqualTo(121);
        assertThat(p.carbs()).isEqualTo(1.8);
        assertThat(p.fiber()).isNull();
        assertThat(p.complete()).isTrue();
    }

    @Test
    void convertsKilojoulesAndSodium() {
        var p = parse("""
                {"status":1,"product":{"product_name_de":"Haferflocken","nutriments":{"energy-kj_100g":1548,
                 "proteins_100g":13.5,"fat_100g":7,"carbohydrates_100g":58.7,"sodium_100g":0.004}}}""");
        assertThat(p.name()).isEqualTo("Haferflocken");
        assertThat(p.kcal()).isEqualTo(370.0);
        assertThat(p.salt()).isEqualTo(0.01);
    }

    @Test
    void unknownCodesAndProductsWithoutFactsAreTold() {
        assertThat(parse("{\"status\":0,\"status_verbose\":\"product not found\"}")).isNull();
        var bare = parse("{\"status\":1,\"product\":{\"product_name\":\"Пряники\",\"nutriments\":{}}}");
        assertThat(bare.name()).isEqualTo("Пряники");
        assertThat(bare.complete()).isFalse();
    }

    @Test
    void asksTheServiceAndSurvivesItsFailures() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/v2/product/", ex -> {
            String code = ex.getRequestURI().getPath().replaceAll(".*/", "");
            byte[] body = switch (code) {
                case "4601234567893" -> """
                        {"status":1,"product":{"product_name_ru":"Сырок","nutriments":{"energy-kcal_100g":407,
                        "proteins_100g":8.5,"fat_100g":26,"carbohydrates_100g":32}}}""".getBytes(StandardCharsets.UTF_8);
                default -> new byte[0];
            };
            int status = switch (code) {
                case "4601234567893" -> 200;
                case "500" -> 500;
                default -> 404;
            };
            assertThat(ex.getRequestHeaders().getFirst("User-Agent")).startsWith("nyam/");
            ex.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
            if (body.length > 0) {
                ex.getResponseBody().write(body);
            }
            ex.close();
        });
        server.start();
        try {
            var off = new OpenFoodFacts("http://127.0.0.1:" + server.getAddress().getPort() + "/", json);
            assertThat(off.find("4601234567893")).hasValueSatisfying(p -> assertThat(p.kcal()).isEqualTo(407));
            assertThat(off.find("4000000000000")).isEmpty();
            assertThat(off.find("500")).isEmpty();
            assertThat(new OpenFoodFacts("http://127.0.0.1:1", json).find("4601234567893")).isEmpty();
        } finally {
            server.stop(0);
        }
    }
}
