package site.muyin.domainthemerouter.service;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import site.muyin.domainthemerouter.model.DomainThemeRoute;

import java.util.List;
import java.util.Optional;

public interface DomainThemeRouteService {

    Flux<DomainThemeRoute> listEnabledRoutes();

    Mono<List<DomainThemeRoute>> listEnabledRoutesAsList();

    /** 读取 routes 分组中的全部绑定（含停用项），保持配置顺序。 */
    Mono<List<DomainThemeRoute>> listRoutes();

    /** 按域名规范化后匹配绑定（忽略端口与大小写，与请求匹配规则一致）。 */
    Mono<Optional<DomainThemeRoute>> findRoute(String domain);

    /** 新增绑定；域名规范化后与现有绑定（含停用项）重复时返回 CONFLICT。 */
    Mono<DomainThemeRoute> createRoute(DomainThemeRoute route);

    /** 按原域名替换绑定；新域名与其它绑定重复返回 CONFLICT，原域名不存在返回 NOT_FOUND。 */
    Mono<DomainThemeRoute> updateRoute(String domain, DomainThemeRoute route);

    /** 按域名删除绑定，返回被删除的绑定；不存在返回 NOT_FOUND。 */
    Mono<DomainThemeRoute> deleteRoute(String domain);
}
