package eu.psapps.nyam.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import eu.psapps.nyam.auth.AuthUser;
import eu.psapps.nyam.auth.Role;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class McpProtocolTest {

    private final McpController mcp = new McpController(null, null, JsonMapper.builder().build());
    private final AuthUser user = new AuthUser(UUID.randomUUID(), "a", "A", Role.ADMIN, null, UUID.randomUUID(), true);

    @SuppressWarnings("unchecked")
    private Map<String, Object> result(Map<String, Object> answer) {
        return (Map<String, Object>) answer.get("result");
    }

    @Test
    void initializeAgreesOnAVersionItKnows() {
        var known = mcp.handle(Map.of("jsonrpc", "2.0", "id", 1, "method", "initialize", "params",
                Map.of("protocolVersion", "2025-06-18")), user, "https://x");
        assertThat(result(known)).containsEntry("protocolVersion", "2025-06-18").containsKey("instructions");
        var future = mcp.handle(Map.of("jsonrpc", "2.0", "id", 2, "method", "initialize", "params",
                Map.of("protocolVersion", "2099-01-01")), user, "https://x");
        assertThat(result(future)).containsEntry("protocolVersion", McpController.PROTOCOL_VERSIONS.get(0));
    }

    @Test
    void notificationsGetNoAnswerAndUnknownMethodsAnError() {
        assertThat(mcp.handle(Map.of("jsonrpc", "2.0", "method", "notifications/initialized"), user, "")).isNull();
        var unknown = mcp.handle(Map.of("jsonrpc", "2.0", "id", 3, "method", "sampling/x"), user, "");
        assertThat(unknown.get("error")).isEqualTo(Map.of("code", -32601, "message", "method not found: sampling/x"));
        assertThat(mcp.handle(Map.of("id", 4, "method", "ping"), user, "").get("error")).isNotNull();
        assertThat(result(mcp.handle(Map.of("jsonrpc", "2.0", "id", 5, "method", "ping"), user, ""))).isEmpty();
        assertThat(result(mcp.handle(Map.of("jsonrpc", "2.0", "id", 6, "method", "prompts/list"), user, "")))
                .isEqualTo(Map.of("prompts", List.of()));
    }

    @Test
    void numbersAndWordsForCards() {
        assertThat(McpTools.n(1450.4)).isEqualTo("1 450");
        assertThat(McpTools.n(980)).isEqualTo("980");
        assertThat(McpTools.plural(1, "день", "дня", "дней")).isEqualTo("день");
        assertThat(McpTools.plural(3, "день", "дня", "дней")).isEqualTo("дня");
        assertThat(McpTools.plural(11, "день", "дня", "дней")).isEqualTo("дней");
        assertThat(McpTools.fold(" Алёша ")).isEqualTo("алеша");
        assertThat(McpTools.m("a", 1, "b", null)).isEqualTo(Map.of("a", 1));
    }

    @Test
    void tokensAreHashedAndPrefixed() {
        assertThat(McpTokens.hash("nyam_x")).hasSize(64).isNotEqualTo("nyam_x");
    }
}
