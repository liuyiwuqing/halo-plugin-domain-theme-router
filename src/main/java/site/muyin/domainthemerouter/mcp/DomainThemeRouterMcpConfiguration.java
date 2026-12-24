package site.muyin.domainthemerouter.mcp;

import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import site.muyin.domainthemerouter.service.DomainThemeRouteMatcher;
import site.muyin.domainthemerouter.service.DomainThemeRouteService;

/** MCP API 由 mcp-server 插件类加载器提供，Provider 不参与组件扫描。 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(name = "run.halo.mcpserver.api.McpToolProvider")
public class DomainThemeRouterMcpConfiguration {
    @Bean
    McpToolSupport domainThemeRouterMcpToolSupport() {
        return new McpToolSupport();
    }

    @Bean
    DomainThemeRouterMcpToolProvider domainThemeRouterMcpToolProvider(McpToolSupport support,
                                                                       DomainThemeRouteService routeService,
                                                                       DomainThemeRouteMatcher routeMatcher) {
        return new DomainThemeRouterMcpToolProvider(support, routeService, routeMatcher);
    }
}
