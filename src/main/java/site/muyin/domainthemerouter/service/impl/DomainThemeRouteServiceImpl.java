package site.muyin.domainthemerouter.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import run.halo.app.extension.ConfigMap;
import run.halo.app.extension.Metadata;
import run.halo.app.extension.ReactiveExtensionClient;
import run.halo.app.plugin.PluginContext;
import run.halo.app.plugin.ReactiveSettingFetcher;
import site.muyin.domainthemerouter.model.DomainThemeRoute;
import site.muyin.domainthemerouter.model.DomainThemeRouteSettings;
import site.muyin.domainthemerouter.service.DomainThemeRouteMatcher;
import site.muyin.domainthemerouter.service.DomainThemeRouteService;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;

@Service
public class DomainThemeRouteServiceImpl implements DomainThemeRouteService {

    private static final String ROUTES_GROUP = "routes";

    private final ReactiveSettingFetcher settingFetcher;
    private final ReactiveExtensionClient client;
    private final PluginContext pluginContext;
    private final DomainThemeRouteMatcher routeMatcher;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public DomainThemeRouteServiceImpl(ReactiveSettingFetcher settingFetcher, ReactiveExtensionClient client,
                                       PluginContext pluginContext, DomainThemeRouteMatcher routeMatcher) {
        this.settingFetcher = settingFetcher;
        this.client = client;
        this.pluginContext = pluginContext;
        this.routeMatcher = routeMatcher;
    }

    @Override
    public Flux<DomainThemeRoute> listEnabledRoutes() {
        return listEnabledRoutesAsList()
                .flatMapMany(Flux::fromIterable);
    }

    @Override
    public Mono<List<DomainThemeRoute>> listEnabledRoutesAsList() {
        return listRoutes()
                .map(routes -> routes.stream()
                        .filter(route -> Boolean.TRUE.equals(route.getEnabled()))
                        .toList());
    }

    @Override
    public Mono<List<DomainThemeRoute>> listRoutes() {
        return settingFetcher.fetch(ROUTES_GROUP, DomainThemeRouteSettings.class)
                .map(settings -> Optional.ofNullable(settings.getBindings())
                        .orElse(Collections.emptyList()))
                .defaultIfEmpty(List.of());
    }

    @Override
    public Mono<Optional<DomainThemeRoute>> findRoute(String domain) {
        return listRoutes().map(routes -> routeMatcher.match(domain, routes));
    }

    @Override
    public Mono<DomainThemeRoute> createRoute(DomainThemeRoute route) {
        var normalized = normalize(route);
        return listRoutes().flatMap(routes -> {
            if (indexOfDomain(routes, normalized.getDomain()) >= 0) {
                return Mono.error(new ResponseStatusException(HttpStatus.CONFLICT,
                        "域名「" + normalized.getDomain() + "」已存在绑定"));
            }
            var updated = new ArrayList<>(routes);
            updated.add(normalized);
            return saveRoutes(updated).thenReturn(normalized);
        });
    }

    @Override
    public Mono<DomainThemeRoute> updateRoute(String domain, DomainThemeRoute route) {
        var normalized = normalize(route);
        return listRoutes().flatMap(routes -> {
            int index = indexOfDomain(routes, domain);
            if (index < 0) {
                return Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "域名「" + domain + "」不存在绑定"));
            }
            int conflict = indexOfDomain(routes, normalized.getDomain());
            if (conflict >= 0 && conflict != index) {
                return Mono.error(new ResponseStatusException(HttpStatus.CONFLICT,
                        "域名「" + normalized.getDomain() + "」已存在绑定"));
            }
            var updated = new ArrayList<>(routes);
            updated.set(index, normalized);
            return saveRoutes(updated).thenReturn(normalized);
        });
    }

    @Override
    public Mono<DomainThemeRoute> deleteRoute(String domain) {
        return listRoutes().flatMap(routes -> {
            int index = indexOfDomain(routes, domain);
            if (index < 0) {
                return Mono.error(new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "域名「" + domain + "」不存在绑定"));
            }
            var updated = new ArrayList<>(routes);
            var removed = updated.remove(index);
            return saveRoutes(updated).thenReturn(removed);
        });
    }

    /** 写入 routes 分组；读取当前 ConfigMap 后只替换 routes 键，其余设置分组保持不变。 */
    private Mono<Void> saveRoutes(List<DomainThemeRoute> routes) {
        String configMapName = pluginContext.getConfigMapName();
        var settings = new DomainThemeRouteSettings();
        settings.setBindings(new ArrayList<>(routes));
        return client.fetch(ConfigMap.class, configMapName)
                .map(Optional::of)
                .defaultIfEmpty(Optional.empty())
                .flatMap(existing -> {
                    var configMap = existing.orElseGet(() -> newConfigMap(configMapName));
                    var data = configMap.getData();
                    if (data == null) {
                        data = new HashMap<>();
                        configMap.setData(data);
                    }
                    try {
                        data.put(ROUTES_GROUP, objectMapper.writeValueAsString(settings));
                    } catch (JsonProcessingException e) {
                        return Mono.error(new IllegalStateException("域名主题路由设置序列化失败", e));
                    }
                    return existing.isPresent() ? client.update(configMap) : client.create(configMap);
                })
                .then();
    }

    private static ConfigMap newConfigMap(String name) {
        var configMap = new ConfigMap();
        var metadata = new Metadata();
        metadata.setName(name);
        configMap.setMetadata(metadata);
        configMap.setData(new HashMap<>());
        return configMap;
    }

    private DomainThemeRoute normalize(DomainThemeRoute route) {
        String domain = normalizeDomain(route.getDomain());
        return new DomainThemeRoute()
                .setDomain(domain)
                .setThemeName(trimToNull(route.getThemeName()))
                .setMenuName(trimToNull(route.getMenuName()))
                .setEnabled(route.getEnabled() == null || route.getEnabled())
                .setRemark(trimToNull(route.getRemark()));
    }

    /** 规范化域名：忽略端口、大小写与首段逗号分隔值；非法域名返回 400。 */
    private String normalizeDomain(String value) {
        return routeMatcher.normalizeRequestDomain(value)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "域名格式无效：" + value));
    }

    private int indexOfDomain(List<DomainThemeRoute> routes, String domain) {
        var normalized = routeMatcher.normalizeRequestDomain(domain).orElse(null);
        if (normalized == null) {
            return -1;
        }
        for (int i = 0; i < routes.size(); i++) {
            var candidate = routes.get(i);
            if (candidate != null && routeMatcher.normalizeRequestDomain(candidate.getDomain())
                    .filter(normalized::equals).isPresent()) {
                return i;
            }
        }
        return -1;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
