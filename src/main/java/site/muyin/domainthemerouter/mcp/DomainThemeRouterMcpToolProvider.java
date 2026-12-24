package site.muyin.domainthemerouter.mcp;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import run.halo.mcpserver.api.McpToolDefinition;
import run.halo.mcpserver.api.McpToolProvider;
import site.muyin.domainthemerouter.model.DomainThemeRoute;
import site.muyin.domainthemerouter.service.DomainThemeRouteMatcher;
import site.muyin.domainthemerouter.service.DomainThemeRouteService;

import java.util.List;
import java.util.Map;

import static site.muyin.domainthemerouter.mcp.McpSchemas.bool;
import static site.muyin.domainthemerouter.mcp.McpSchemas.fields;
import static site.muyin.domainthemerouter.mcp.McpSchemas.object;
import static site.muyin.domainthemerouter.mcp.McpSchemas.optionalText;
import static site.muyin.domainthemerouter.mcp.McpSchemas.text;

/** 域名主题路由插件 MCP 工具：查看、解析与维护域名到主题/菜单的绑定。 */
public final class DomainThemeRouterMcpToolProvider implements McpToolProvider {
    private static final String ROUTE_FIELDS_DESCRIPTION = "domain: host only, port ignored; themeName: Halo theme metadata.name; menuName: optional menu metadata.name; enabled: default true; remark: optional";

    private final McpToolSupport support;
    private final DomainThemeRouteService routeService;
    private final DomainThemeRouteMatcher routeMatcher;

    DomainThemeRouterMcpToolProvider(McpToolSupport support, DomainThemeRouteService routeService,
                                     DomainThemeRouteMatcher routeMatcher) {
        this.support = support;
        this.routeService = routeService;
        this.routeMatcher = routeMatcher;
    }

    @Override
    public Flux<McpToolDefinition> tools() {
        return Flux.just(
                support.tool("list_domain_theme_routes", "查询域名主题绑定列表", "List all domain-to-theme bindings in configured order, including disabled ones. Read-only.",
                        true, true, object(fields()), McpOutputs.routes(),
                        args -> routeService.listRoutes().map(McpViews::routes)),
                support.tool("get_domain_theme_route", "查询域名主题绑定详情", "Get the binding whose domain matches the input domain (normalized: host only, lower-case, port ignored). Read-only.",
                        true, true, object(fields("domain", text(253)), "domain"), McpOutputs.route(),
                        args -> routeService.findRoute((String) args.get("domain"))
                                .flatMap(Mono::justOrEmpty)
                                .map(McpViews::route)),
                support.tool("resolve_domain_theme_route", "解析域名命中的主题绑定", "Resolve which enabled binding a request Host/X-Forwarded-Host would hit, using the same normalization as request routing. matched=false when nothing matches. Read-only.",
                        true, true, object(fields("domain", text(253)), "domain"), McpOutputs.resolved(),
                        args -> resolve((String) args.get("domain"))),
                support.tool("create_domain_theme_route", "新增域名主题绑定", "Append a binding. Domain is normalized (port removed, lower-case); duplicate domain returns CONFLICT. " + ROUTE_FIELDS_DESCRIPTION,
                        false, false, object(fields("domain", text(253), "themeName", text(128),
                                "menuName", optionalText(128), "enabled", bool(), "remark", optionalText(500)),
                                "domain", "themeName"), McpOutputs.route(),
                        args -> routeService.createRoute(toRoute(args)).map(McpViews::route)),
                support.tool("update_domain_theme_route", "更新域名主题绑定", "Replace the binding matched by the input domain. The new domain may differ (re-points the binding); duplicate of another binding returns CONFLICT, absent input domain returns NOT_FOUND. " + ROUTE_FIELDS_DESCRIPTION,
                        false, true, object(fields("domain", text(253), "themeName", text(128),
                                "menuName", optionalText(128), "enabled", bool(), "remark", optionalText(500)),
                                "domain", "themeName"), McpOutputs.route(),
                        args -> routeService.updateRoute((String) args.get("domain"), toRoute(args))
                                .map(McpViews::route)),
                support.tool("delete_domain_theme_route", "删除域名主题绑定", "Remove the binding matched by the input domain (normalized). Returns NOT_FOUND when absent.",
                        false, true, object(fields("domain", text(253)), "domain"), McpOutputs.deleted(),
                        args -> routeService.deleteRoute((String) args.get("domain"))
                                .map(removed -> McpViews.deleted(removed.getDomain()))));
    }

    private Mono<Map<String, Object>> resolve(String domain) {
        String normalized = routeMatcher.normalizeRequestDomain(domain).orElse(null);
        if (normalized == null) {
            return Mono.just(McpViews.resolved(false, domain, null));
        }
        return routeService.findRoute(domain)
                .map(route -> route.map(value -> McpViews.resolved(true, normalized, value))
                        .orElseGet(() -> McpViews.resolved(false, normalized, null)));
    }

    private static DomainThemeRoute toRoute(Map<String, Object> args) {
        return new DomainThemeRoute()
                .setDomain((String) args.get("domain"))
                .setThemeName((String) args.get("themeName"))
                .setMenuName((String) args.get("menuName"))
                .setEnabled(args.get("enabled") instanceof Boolean enabled ? enabled : Boolean.TRUE)
                .setRemark((String) args.get("remark"));
    }

    static List<String> readOnlyTools() {
        return List.of("list_domain_theme_routes", "get_domain_theme_route", "resolve_domain_theme_route");
    }
}
