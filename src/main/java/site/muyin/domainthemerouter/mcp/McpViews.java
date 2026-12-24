package site.muyin.domainthemerouter.mcp;

import site.muyin.domainthemerouter.model.DomainThemeRoute;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** MCP 输出的视图构造，字段与输入 schema 保持一致。 */
final class McpViews {
    private McpViews() {
    }

    static Map<String, Object> route(DomainThemeRoute route) {
        return values("domain", route.getDomain(), "themeName", route.getThemeName(),
                "menuName", route.getMenuName(), "enabled", Boolean.TRUE.equals(route.getEnabled()),
                "remark", route.getRemark());
    }

    static Map<String, Object> routes(List<DomainThemeRoute> routes) {
        return values("items", routes.stream().map(McpViews::route).toList());
    }

    /** 解析结果：命中返回 route 字段，未命中返回 matched=false。 */
    static Map<String, Object> resolved(boolean matched, String requestDomain, DomainThemeRoute route) {
        var map = new LinkedHashMap<String, Object>();
        map.put("matched", matched);
        map.put("requestDomain", requestDomain);
        if (route != null) {
            map.put("domain", route.getDomain());
            map.put("themeName", route.getThemeName());
            map.put("menuName", route.getMenuName());
            map.put("enabled", Boolean.TRUE.equals(route.getEnabled()));
            map.put("remark", route.getRemark());
        }
        return map;
    }

    static Map<String, Object> deleted(String domain) {
        return values("deleted", true, "domain", domain);
    }

    static Map<String, Object> values(Object... pairs) {
        var map = new LinkedHashMap<String, Object>();
        for (int i = 0; i < pairs.length; i += 2) {
            Object value = pairs[i + 1];
            if (value != null) {
                map.put((String) pairs[i], value);
            }
        }
        return map;
    }
}
