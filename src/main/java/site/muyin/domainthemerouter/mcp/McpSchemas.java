package site.muyin.domainthemerouter.mcp;

import run.halo.mcpserver.api.McpToolException;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 工具仅接受明确字段；直接调用 Handler 时也执行同样的输入校验。 */
final class McpSchemas {
    private McpSchemas() {
    }

    static Map<String, Object> object(Map<String, Object> properties, String... required) {
        return Map.of("type", "object", "properties", properties,
                "required", List.of(required), "additionalProperties", false);
    }

    static Map<String, Object> fields(Object... pairs) {
        var map = new LinkedHashMap<String, Object>();
        for (int i = 0; i < pairs.length; i += 2) map.put((String) pairs[i], pairs[i + 1]);
        return map;
    }

    static Map<String, Object> text(int max) {
        return Map.of("type", "string", "minLength", 1, "maxLength", max);
    }

    static Map<String, Object> optionalText(int max) {
        return Map.of("type", "string", "maxLength", max);
    }

    static Map<String, Object> integer(long min, long max) {
        return Map.of("type", "integer", "minimum", min, "maximum", max);
    }

    static Map<String, Object> bool() {
        return Map.of("type", "boolean");
    }

    static Map<String, Object> choice(Object... values) {
        var options = Arrays.stream(values).map(value -> value instanceof Enum<?> e ? e.name() : value).toList();
        return Map.of("type", options.get(0) instanceof Number ? "integer" : "string", "enum", options);
    }

    /** 分页查询输入：page 从 1 开始、size 最大 100；缺省由 query 对象取默认值。 */
    static Map<String, Object> paged(Map<String, Object> filterFields) {
        var properties = new LinkedHashMap<String, Object>(filterFields);
        properties.put("page", integer(1, 100_000));
        properties.put("size", integer(1, 100));
        return object(properties);
    }

    static Map<String, Object> stringArray(int maxItems) {
        return Map.of("type", "array", "maxItems", maxItems,
                "items", Map.of("type", "string", "minLength", 1, "maxLength", 200));
    }

    @SuppressWarnings("unchecked")
    static void validate(Map<String, Object> schema, Object value) {
        String type = (String) schema.get("type");
        if (value == null) throw invalid("Null arguments are not supported");
        switch (type) {
            case "object" -> {
                if (!(value instanceof Map<?, ?> map)) throw invalid("Expected an object");
                var properties = (Map<String, Object>) schema.getOrDefault("properties", Map.of());
                for (String key : (List<String>) schema.getOrDefault("required", List.of())) {
                    if (!map.containsKey(key)) throw invalid("Missing field: " + key);
                }
                for (var entry : map.entrySet()) {
                    Object field = properties.get(entry.getKey());
                    if (field == null) throw invalid("Unknown field: " + entry.getKey());
                    validate((Map<String, Object>) field, entry.getValue());
                }
            }
            case "string" -> {
                if (!(value instanceof String s)) throw invalid("Expected a string");
                if (s.length() < ((Number) schema.getOrDefault("minLength", 0)).intValue()
                        || s.length() > ((Number) schema.getOrDefault("maxLength", Integer.MAX_VALUE)).intValue()
                        || (schema.containsKey("minLength") && s.isBlank())) throw invalid("Invalid string length");
            }
            case "integer", "number" -> {
                if (!(value instanceof Number)) throw invalid("Expected a number");
                BigDecimal number;
                try { number = new BigDecimal(value.toString()); }
                catch (NumberFormatException e) { throw invalid("Number must be finite"); }
                if ("integer".equals(type) && number.stripTrailingZeros().scale() > 0) throw invalid("Expected an integer");
                if (schema.containsKey("minimum") && number.compareTo(decimal(schema.get("minimum"))) < 0
                        || schema.containsKey("maximum") && number.compareTo(decimal(schema.get("maximum"))) > 0) {
                    throw invalid("Number is outside the allowed range");
                }
            }
            case "boolean" -> { if (!(value instanceof Boolean)) throw invalid("Expected a boolean"); }
            case "array" -> {
                if (!(value instanceof List<?> list)) throw invalid("Expected an array");
                if (list.size() > ((Number) schema.getOrDefault("maxItems", Integer.MAX_VALUE)).intValue()) {
                    throw invalid("Too many items");
                }
                if (schema.get("items") instanceof Map<?, ?> item) {
                    for (Object element : list) validate((Map<String, Object>) item, element);
                }
            }
            default -> throw new IllegalStateException("Unsupported input schema type: " + type);
        }
        if (schema.containsKey("enum")) {
            boolean allowed = ((List<?>) schema.get("enum")).stream().anyMatch(item ->
                    item instanceof Number && value instanceof Number
                            ? decimal(item).compareTo(decimal(value)) == 0 : item.equals(value));
            if (!allowed) throw invalid("Unsupported enum value");
        }
    }

    static BigDecimal decimal(Object value) {
        return new BigDecimal(value.toString());
    }

    static McpToolException invalid(String message) {
        return new McpToolException("INVALID_ARGUMENT", message);
    }
}
