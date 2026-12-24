package site.muyin.domainthemerouter.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import run.halo.app.extension.ConfigMap;
import run.halo.app.extension.Metadata;
import run.halo.app.extension.ReactiveExtensionClient;
import run.halo.app.plugin.PluginContext;
import run.halo.app.plugin.ReactiveSettingFetcher;
import site.muyin.domainthemerouter.model.DomainThemeRoute;
import site.muyin.domainthemerouter.model.DomainThemeRouteSettings;
import site.muyin.domainthemerouter.service.impl.DomainThemeRouteServiceImpl;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class DomainThemeRouteServiceImplTest {
    private static final String CONFIG_MAP_NAME = "domain-theme-router-configmap";

    private ReactiveSettingFetcher settingFetcher;
    private ReactiveExtensionClient client;
    private PluginContext pluginContext;
    private DomainThemeRouteServiceImpl service;

    @BeforeEach
    void setup() {
        settingFetcher = mock(ReactiveSettingFetcher.class);
        client = mock(ReactiveExtensionClient.class);
        pluginContext = mock(PluginContext.class);
        when(pluginContext.getConfigMapName()).thenReturn(CONFIG_MAP_NAME);
        service = new DomainThemeRouteServiceImpl(settingFetcher, client, pluginContext,
                new DomainThemeRouteMatcher());
    }

    private void existingRoutes(DomainThemeRoute... routes) {
        var settings = new DomainThemeRouteSettings();
        settings.setBindings(new ArrayList<>(List.of(routes)));
        when(settingFetcher.fetch("routes", DomainThemeRouteSettings.class)).thenReturn(Mono.just(settings));
    }

    private static DomainThemeRoute route(String domain, String themeName, boolean enabled) {
        return new DomainThemeRoute().setDomain(domain).setThemeName(themeName).setEnabled(enabled);
    }

    private static ConfigMap configMap(String routesJson) {
        var configMap = new ConfigMap();
        var metadata = new Metadata();
        metadata.setName(CONFIG_MAP_NAME);
        configMap.setMetadata(metadata);
        configMap.setData(new HashMap<>(java.util.Map.of("other-group", "{}")));
        if (routesJson != null) {
            configMap.getData().put("routes", routesJson);
        }
        return configMap;
    }

    @Test
    void listRoutesIncludesDisabledBindings() {
        existingRoutes(route("a.test", "theme-a", true), route("b.test", "theme-b", false));
        var routes = service.listRoutes().block();
        assertEquals(2, routes.size());
        assertEquals(1, service.listEnabledRoutesAsList().block().size());
    }

    @Test
    void createRouteNormalizesAndPreservesOtherGroups() throws Exception {
        existingRoutes(route("a.test", "theme-a", true));
        var stored = configMap("{\"bindings\":[]}");
        when(client.fetch(ConfigMap.class, CONFIG_MAP_NAME)).thenReturn(Mono.just(stored));
        when(client.update(stored)).thenReturn(Mono.just(stored));

        var created = service.createRoute(new DomainThemeRoute().setDomain(" Demo.Muyin.Site:443 ")
                .setThemeName(" theme-b ").setMenuName(" ").setRemark(" note ")).block();

        assertEquals("demo.muyin.site", created.getDomain());
        assertEquals("theme-b", created.getThemeName());
        assertNull(created.getMenuName());
        assertEquals("note", created.getRemark());
        assertTrue(created.getEnabled());
        var saved = stored.getData().get("routes");
        var settings = new ObjectMapper().readValue(saved, DomainThemeRouteSettings.class);
        assertEquals(2, settings.getBindings().size());
        assertEquals("a.test", settings.getBindings().get(0).getDomain());
        assertEquals("demo.muyin.site", settings.getBindings().get(1).getDomain());
        assertEquals("{}", stored.getData().get("other-group"));
    }

    @Test
    void createRouteCreatesConfigMapWhenAbsent() {
        existingRoutes();
        when(client.fetch(ConfigMap.class, CONFIG_MAP_NAME)).thenReturn(Mono.empty());
        when(client.create(any(ConfigMap.class))).thenAnswer(invocation -> Mono.just(invocation.getArgument(0)));

        assertNotNull(service.createRoute(route("NEW.test", "theme-a", true)).block());
        verify(client).create(argThat((ConfigMap saved) ->
                saved.getMetadata().getName().equals(CONFIG_MAP_NAME)
                        && saved.getData().get("routes").contains("new.test")));
    }

    @Test
    void createRouteRejectsDuplicateDomainRegardlessOfCaseOrPort() {
        existingRoutes(route("demo.muyin.site", "theme-a", false));
        var error = assertThrows(ResponseStatusException.class,
                () -> service.createRoute(route("DEMO.muyin.site:8443", "theme-b", true)).block());
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        verifyNoInteractions(client);
    }

    @Test
    void updateRouteReplacesMatchedBindingAndAllowsDomainChange() throws Exception {
        existingRoutes(route("a.test", "theme-a", true), route("b.test", "theme-b", true));
        var stored = configMap(null);
        when(client.fetch(ConfigMap.class, CONFIG_MAP_NAME)).thenReturn(Mono.just(stored));
        when(client.update(stored)).thenReturn(Mono.just(stored));

        var updated = service.updateRoute("A.test:443", route("c.test", "theme-c", false)).block();
        assertEquals("c.test", updated.getDomain());
        assertEquals(false, updated.getEnabled());
        var settings = new ObjectMapper().readValue(stored.getData().get("routes"),
                DomainThemeRouteSettings.class);
        assertEquals("c.test", settings.getBindings().get(0).getDomain());
        assertEquals("b.test", settings.getBindings().get(1).getDomain());
    }

    @Test
    void updateRouteRejectsConflictAndMissing() {
        existingRoutes(route("a.test", "theme-a", true), route("b.test", "theme-b", true));
        var conflict = assertThrows(ResponseStatusException.class,
                () -> service.updateRoute("a.test", route("B.test", "theme-c", true)).block());
        assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());

        var missing = assertThrows(ResponseStatusException.class,
                () -> service.updateRoute("none.test", route("c.test", "theme-c", true)).block());
        assertEquals(HttpStatus.NOT_FOUND, missing.getStatusCode());
        verifyNoInteractions(client);
    }

    @Test
    void deleteRouteRemovesMatchedBindingAndReportsMissing() {
        existingRoutes(route("a.test", "theme-a", true), route("b.test", "theme-b", true));
        var stored = configMap(null);
        when(client.fetch(ConfigMap.class, CONFIG_MAP_NAME)).thenReturn(Mono.just(stored));
        when(client.update(stored)).thenReturn(Mono.just(stored));

        var removed = service.deleteRoute("A.test").block();
        assertEquals("a.test", removed.getDomain());
        assertFalse(stored.getData().get("routes").contains("\"a.test\""));

        var missing = assertThrows(ResponseStatusException.class,
                () -> service.deleteRoute("none.test").block());
        assertEquals(HttpStatus.NOT_FOUND, missing.getStatusCode());
    }

    @Test
    void invalidDomainReturnsBadRequest() {
        existingRoutes();
        var error = assertThrows(ResponseStatusException.class,
                () -> service.createRoute(route("not a domain", "theme-a", true)).block());
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
    }
}
