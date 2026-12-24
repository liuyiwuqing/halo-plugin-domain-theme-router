package site.muyin.domainthemerouter.mcp;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;
import run.halo.mcpserver.api.McpToolDefinition;
import run.halo.mcpserver.api.McpToolInvocation;
import run.halo.mcpserver.api.McpToolResult;
import site.muyin.domainthemerouter.model.DomainThemeRoute;
import site.muyin.domainthemerouter.service.DomainThemeRouteMatcher;
import site.muyin.domainthemerouter.service.DomainThemeRouteService;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DomainThemeRouterMcpToolProviderTest {
    private DomainThemeRouteService routeService;
    private DomainThemeRouteMatcher routeMatcher;
    private List<McpToolDefinition> tools;

    @BeforeEach
    void setup() {
        routeService = mock(DomainThemeRouteService.class);
        routeMatcher = new DomainThemeRouteMatcher();
        tools = new DomainThemeRouterMcpToolProvider(new McpToolSupport(), routeService, routeMatcher)
                .tools().collectList().block();
    }

    private McpToolDefinition tool(String name) {
        return tools.stream().filter(t -> t.name().equals(name)).findFirst().orElseThrow();
    }

    private McpToolResult invoke(String name, Map<String, Object> args) {
        return tool(name).handler().execute(new McpToolInvocation(name, args)).block();
    }

    private static void assertError(McpToolResult result, String code) {
        assertTrue(result.error());
        assertEquals(code, ((Map<?, ?>) result.structuredContent().get("error")).get("code"));
    }

    private static DomainThemeRoute route(String domain, String themeName, boolean enabled) {
        return new DomainThemeRoute().setDomain(domain).setThemeName(themeName).setEnabled(enabled);
    }

    @Test
    void registersAllToolsAndFlags() {
        assertEquals(List.of("list_domain_theme_routes", "get_domain_theme_route", "resolve_domain_theme_route",
                "create_domain_theme_route", "update_domain_theme_route", "delete_domain_theme_route"),
                tools.stream().map(McpToolDefinition::name).toList());
        assertEquals(List.of("list_domain_theme_routes", "get_domain_theme_route", "resolve_domain_theme_route"),
                tools.stream().filter(t -> t.annotations().readOnlyHint()).map(McpToolDefinition::name).toList());
        assertTrue(tool("update_domain_theme_route").annotations().idempotentHint());
        assertTrue(tool("delete_domain_theme_route").annotations().idempotentHint());
        assertFalse(tool("create_domain_theme_route").annotations().idempotentHint());
        assertFalse(tool("create_domain_theme_route").annotations().destructiveHint());
        assertFalse(tool("list_domain_theme_routes").annotations().destructiveHint());
    }

    @Test
    void invalidArgumentsReturnStructuredError() {
        assertError(invoke("list_domain_theme_routes", Map.of("extra", 1)), "INVALID_ARGUMENT");
        assertError(invoke("get_domain_theme_route", Map.of("domain", " ")), "INVALID_ARGUMENT");
        assertError(invoke("create_domain_theme_route", Map.of("domain", "a.test")), "INVALID_ARGUMENT");
        assertError(invoke("create_domain_theme_route", Map.of("domain", "a.test", "themeName", "t",
                "enabled", "yes")), "INVALID_ARGUMENT");
        verifyNoInteractions(routeService);
    }

    @Test
    void listRoutesKeepsOrderAndDisabledItems() {
        when(routeService.listRoutes()).thenReturn(Mono.just(List.of(
                route("demo.muyin.site", "theme-a", true), route("test.muyin.site", "theme-b", false))));
        var result = invoke("list_domain_theme_routes", Map.of());
        assertFalse(result.error());
        var items = (List<?>) result.structuredContent().get("items");
        assertEquals(2, items.size());
        assertEquals("demo.muyin.site", ((Map<?, ?>) items.get(0)).get("domain"));
        assertEquals(false, ((Map<?, ?>) items.get(1)).get("enabled"));
    }

    @Test
    void getRouteNormalizesInputDomain() {
        when(routeService.findRoute("DEMO.muyin.site:443"))
                .thenReturn(Mono.just(Optional.of(route("demo.muyin.site", "theme-a", true))));
        var result = invoke("get_domain_theme_route", Map.of("domain", "DEMO.muyin.site:443"));
        assertFalse(result.error());
        assertEquals("theme-a", result.structuredContent().get("themeName"));
        assertEquals(true, result.structuredContent().get("enabled"));

        when(routeService.findRoute("none.muyin.site")).thenReturn(Mono.just(Optional.empty()));
        assertError(invoke("get_domain_theme_route", Map.of("domain", "none.muyin.site")), "NOT_FOUND");
    }

    @Test
    void resolveReturnsMatchedFalseWhenNothingHits() {
        when(routeService.findRoute("test.muyin.site")).thenReturn(Mono.just(Optional.empty()));
        var result = invoke("resolve_domain_theme_route", Map.of("domain", "test.muyin.site"));
        assertFalse(result.error());
        assertEquals(false, result.structuredContent().get("matched"));
        assertEquals("test.muyin.site", result.structuredContent().get("requestDomain"));

        when(routeService.findRoute("DEMO.muyin.site:443"))
                .thenReturn(Mono.just(Optional.of(route("demo.muyin.site", "theme-a", true))));
        var matched = invoke("resolve_domain_theme_route", Map.of("domain", "DEMO.muyin.site:443"));
        assertFalse(matched.error());
        assertEquals(true, matched.structuredContent().get("matched"));
        assertEquals("demo.muyin.site", matched.structuredContent().get("requestDomain"));
        assertEquals("theme-a", matched.structuredContent().get("themeName"));
    }

    @Test
    void createRoutePassesNormalizedFieldsToService() {
        when(routeService.createRoute(any())).thenAnswer(invocation -> Mono.just(invocation.getArgument(0)));
        var result = invoke("create_domain_theme_route", Map.of("domain", "Demo.Muyin.Site:443",
                "themeName", "theme-a", "remark", "主站"));
        assertFalse(result.error());
        assertEquals("Demo.Muyin.Site:443", result.structuredContent().get("domain"));
        verify(routeService).createRoute(argThat(route -> route.getDomain().equals("Demo.Muyin.Site:443")
                && route.getThemeName().equals("theme-a")
                && route.getMenuName() == null
                && Boolean.TRUE.equals(route.getEnabled())
                && route.getRemark().equals("主站")));
    }

    @Test
    void updateAndDeleteDelegateWithInputDomain() {
        when(routeService.updateRoute(eq("demo.muyin.site"), any()))
                .thenReturn(Mono.just(route("demo.muyin.site", "theme-c", true)));
        var updated = invoke("update_domain_theme_route", Map.of("domain", "demo.muyin.site",
                "themeName", "theme-c", "enabled", true));
        assertFalse(updated.error());
        assertEquals("theme-c", updated.structuredContent().get("themeName"));

        when(routeService.deleteRoute("demo.muyin.site"))
                .thenReturn(Mono.just(route("demo.muyin.site", "theme-c", true)));
        var deleted = invoke("delete_domain_theme_route", Map.of("domain", "demo.muyin.site"));
        assertFalse(deleted.error());
        assertEquals(Map.of("deleted", true, "domain", "demo.muyin.site"), deleted.structuredContent());
    }

    @Test
    void errorsMapToStructuredCodesWithoutLeaks() {
        when(routeService.createRoute(any()))
                .thenReturn(Mono.error(new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.CONFLICT, "域名「demo.muyin.site」已存在绑定")));
        var conflict = invoke("create_domain_theme_route", Map.of("domain", "demo.muyin.site", "themeName", "t"));
        assertError(conflict, "CONFLICT");

        when(routeService.listRoutes()).thenReturn(Mono.error(new IllegalStateException("secret=config")));
        var failed = invoke("list_domain_theme_routes", Map.of());
        assertError(failed, "INTERNAL");
        assertFalse(failed.structuredContent().toString().contains("secret=config"));
    }
}
