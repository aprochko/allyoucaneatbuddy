package eu.psapps.nyam.mcp;

import eu.psapps.nyam.auth.AuthUser;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/**
 * MCP (Model Context Protocol) for ps:link, Claude and other assistants (docs/mcp.md). Streamable HTTP, stateless:
 * every POST carries one JSON-RPC message (or a batch) and gets plain JSON back; no sessions, no SSE stream, so it
 * keeps working while autodeploy swaps containers. The person's token goes in "Authorization: Bearer" or in the path
 * /mcp/&lt;token&gt; (forms without a header field); the assistant then acts as that person, with their rights.
 */
@RestController
public class McpController {

    private static final Logger log = LoggerFactory.getLogger(McpController.class);
    static final List<String> PROTOCOL_VERSIONS = List.of("2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05");
    static final String INSTRUCTIONS = """
            Food diary of one family (All You Can Eat Buddy, «Nyam»): what each person ate by meal, kcal and \
            nutrients against personal daily targets, water, weight. Names, foods and meals are in Russian; answer \
            in the user's language. Start with get_overview: the current local time and day, who is asking, each \
            person's profile and meals. Without a profile the tools take the caller's own. To log food from a photo \
            or words, split it into foods with grams and your estimate per 100 g (or food_id from search_foods), \
            then call log_food once per meal; a correction («котлета была больше», «без масла») is set_grams or \
            delete_item on ids from get_day, not a new entry. The family sees every change in the app at once: say \
            what will be written before writing. Results carry a ready card for the chat; do not repeat its numbers \
            as a table, add only what matters (one or two sentences, advice if asked).""";

    private final McpTools tools;
    private final McpTokens tokens;
    private final JsonMapper json;

    public McpController(McpTools tools, McpTokens tokens, JsonMapper json) {
        this.tools = tools;
        this.tokens = tokens;
        this.json = json;
    }

    @PostMapping(path = {"/mcp", "/mcp/{token}"}, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Object> post(@PathVariable(required = false) String token, @RequestBody(required = false)
            String body, HttpServletRequest request) throws InterruptedException {
        Optional<AuthUser> user = tokens.authenticate(token != null ? token : bearer(request));
        if (user.isEmpty()) {
            // Never the token itself: whether one came, and how (path or header).
            log.info("MCP 401: {} token, {}", token != null ? "path" : request.getHeader("Authorization") != null
                    ? "header" : "no", request.getHeader("User-Agent"));
            Thread.sleep(1000); // slows down guessing
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("error", "нужен токен ассистента"));
        }
        Object message;
        try {
            message = json.readValue(body == null ? "" : body, Object.class);
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest().body(error(null, -32700, "parse error"));
        }
        String base = base(request);
        if (message instanceof List<?> batch) {
            List<Object> answers = new ArrayList<>();
            for (Object m : batch) {
                Map<String, Object> a = handle(m, user.get(), base);
                if (a != null) {
                    answers.add(a);
                }
            }
            return answers.isEmpty() ? ResponseEntity.accepted().build() : ResponseEntity.ok(answers);
        }
        Map<String, Object> answer = handle(message, user.get(), base);
        return answer == null ? ResponseEntity.accepted().build() : ResponseEntity.ok(answer);
    }

    /** No server-initiated stream and no sessions to end: the transport allows 405. */
    @RequestMapping(path = {"/mcp", "/mcp/{token}"}, method = {RequestMethod.GET, RequestMethod.DELETE})
    public ResponseEntity<Void> noStream() {
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED).header("Allow", "POST").build();
    }

    @SuppressWarnings("unchecked")
    Map<String, Object> handle(Object raw, AuthUser user, String base) {
        if (!(raw instanceof Map<?, ?> m) || !"2.0".equals(m.get("jsonrpc"))) {
            return error(null, -32600, "invalid request");
        }
        Map<String, Object> message = (Map<String, Object>) m;
        if (!message.containsKey("method") || !message.containsKey("id")) {
            return null; // a response, or a notification (initialized, cancelled…)
        }
        Object id = message.get("id");
        String method = String.valueOf(message.get("method"));
        Map<String, Object> params = message.get("params") instanceof Map<?, ?> p ? (Map<String, Object>) p
                : Map.of();
        log.info("MCP {}{} by {}", method, "tools/call".equals(method) ? " " + params.get("name") : "", user.login());
        Object result;
        switch (method) {
            case "initialize" -> {
                Object asked = params.get("protocolVersion");
                result = McpTools.m("protocolVersion", PROTOCOL_VERSIONS.contains(asked) ? asked
                                : PROTOCOL_VERSIONS.get(0),
                        "capabilities", Map.of("tools", Map.of("listChanged", false)),
                        "serverInfo", Map.of("name", "nyam", "title", "Дневник питания", "version", "1.0.0"),
                        "instructions", INSTRUCTIONS);
            }
            case "ping" -> result = Map.of();
            case "tools/list" -> result = Map.of("tools", tools.all().stream().map(t -> describe(t, user)).toList());
            case "tools/call" -> {
                Object name = params.get("name");
                var tool = tools.find(String.valueOf(name));
                if (tool.isEmpty()) {
                    return error(id, -32602, "unknown tool: " + name);
                }
                Object args = params.get("arguments");
                if (args != null && !(args instanceof Map<?, ?>)) {
                    return error(id, -32602, "arguments must be an object");
                }
                result = call(tool.get(), user, args == null ? Map.of() : (Map<String, Object>) args, base);
            }
            case "resources/list" -> result = Map.of("resources", List.of());
            case "prompts/list" -> result = Map.of("prompts", List.of());
            default -> {
                return error(id, -32601, "method not found: " + method);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("jsonrpc", "2.0");
        out.put("id", id);
        out.put("result", result);
        return out;
    }

    private Map<String, Object> describe(McpTools.Tool t, AuthUser user) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("name", t.name());
        d.put("title", t.title());
        d.put("description", t.description());
        d.put("inputSchema", t.inputSchema());
        d.put("annotations", Map.of("title", t.title(), "readOnlyHint", t.read(), "destructiveHint",
                t.destructive(), "idempotentHint", t.read(), "openWorldHint", false));
        Map<String, Object> form = t.read() ? null : tools.form(t.name(), user);
        if (form != null) {
            d.put("_meta", Map.of("pslink/form", form));
        }
        return d;
    }

    private Map<String, Object> call(McpTools.Tool tool, AuthUser user, Map<String, Object> args, String base) {
        try {
            McpTools.Result r = tools.run(tool, user, args, base);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("content", List.of(Map.of("type", "text", "text", json.writeValueAsString(r.data()))));
            out.put("structuredContent", r.data());
            out.put("isError", false);
            if (r.view() != null) {
                out.put("_meta", Map.of("pslink/view", r.view()));
            }
            return out;
        } catch (McpTools.ToolError e) {
            log.info("MCP tool {} refused: {}", tool.name(), e.getMessage());
            return Map.of("content", List.of(Map.of("type", "text", "text", e.getMessage())), "isError", true);
        } catch (RuntimeException e) {
            log.warn("MCP tool {} failed", tool.name(), e);
            return Map.of("content", List.of(Map.of("type", "text", "text", "Internal error, try again later.")),
                    "isError", true);
        }
    }

    private static Map<String, Object> error(Object id, int code, String message) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("jsonrpc", "2.0");
        out.put("id", id);
        out.put("error", Map.of("code", code, "message", message));
        return out;
    }

    private static String bearer(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        return header != null && header.regionMatches(true, 0, "Bearer ", 0, 7) ? header.substring(7).strip() : null;
    }

    /** The app's address for links in cards, as the client reached it. */
    private static String base(HttpServletRequest request) {
        String host = request.getHeader("X-Forwarded-Host");
        String proto = request.getHeader("X-Forwarded-Proto");
        if (host == null) {
            host = request.getServerName() + (request.getServerPort() == 80 || request.getServerPort() == 443 ? ""
                    : ":" + request.getServerPort());
        }
        return (proto == null ? request.getScheme() : proto) + "://" + host;
    }
}
