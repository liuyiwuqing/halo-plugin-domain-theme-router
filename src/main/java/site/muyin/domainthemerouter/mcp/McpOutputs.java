package site.muyin.domainthemerouter.mcp;

import java.util.List;
import java.util.Map;

/** 工具输出 schema，与 Provider 的返回结构保持一致。 */
final class McpOutputs {
    private McpOutputs() {
    }

    static Map<String, Object> route() {
        return model(List.of("domain", "themeName"), List.of("enabled"),
                List.of("menuName", "remark"));
    }

    static Map<String, Object> routes() {
        return model(List.of("items"), List.of(), List.of(), Map.of("items", arrayOf(route())));
    }

    static Map<String, Object> resolved() {
        return model(List.of("matched", "requestDomain"), List.of("matched"),
                List.of("domain", "themeName", "menuName", "enabled", "remark"));
    }

    static Map<String, Object> deleted() {
        return model(List.of("deleted", "domain"), List.of("deleted", "domain"), List.of());
    }

    private static Map<String, Object> model(List<String> strings, List<String> booleans,
                                             List<String> optionalStrings) {
        return model(strings, booleans, optionalStrings, Map.of());
    }

    private static Map<String, Object> model(List<String> strings, List<String> booleans,
                                             List<String> optionalStrings, Map<String, Object> extra) {
        var properties = new java.util.LinkedHashMap<String, Object>();
        var required = new java.util.ArrayList<String>();
        for (String name : strings) {
            properties.put(name, Map.of("type", "string"));
            required.add(name);
        }
        for (String name : booleans) {
            properties.put(name, Map.of("type", "boolean"));
            required.add(name);
        }
        for (String name : optionalStrings) {
            properties.put(name, Map.of("type", "string"));
        }
        for (var entry : extra.entrySet()) {
            properties.put(entry.getKey(), entry.getValue());
            required.add(entry.getKey());
        }
        return McpSchemas.object(properties, required.toArray(String[]::new));
    }

    private static Map<String, Object> arrayOf(Map<String, Object> item) {
        return Map.of("type", "array", "items", item);
    }
}
