# MCP 接入

本插件通过 `site.muyin.domainthemerouter.mcp` 包向 Halo MCP Server 暴露域名→主题/菜单绑定的查看、解析与维护工具。

## 依赖与注册

- `build.gradle`：`ext.mcpServerApiVersion = '1.5.0'`，`compileOnly` 与 `testImplementation` 引入 `run.halo.mcpserver:api`（原有 `run.halo.app:api`、`spring-boot-starter-test`、`reactor-test`、`junit-platform-launcher` 保持不变）。
- `plugin.yaml`：`spec.pluginDependencies` 追加可选依赖 `"mcp-server?": ">=1.5.0 & <2.0.0"`。
- `DomainThemeRouterMcpConfiguration`：`@ConditionalOnClass(name = "run.halo.mcpserver.api.McpToolProvider")` 条件注册 `McpToolSupport` 与 `DomainThemeRouterMcpToolProvider`（依赖 `DomainThemeRouteService`、`DomainThemeRouteMatcher`）。

## 工具清单（6 个，只读 3 个）

| 工具 | 只读 | 说明 |
| --- | --- | --- |
| `list_domain_theme_routes` | 是 | 按配置顺序列出全部绑定（含停用） |
| `get_domain_theme_route` | 是 | 按输入域名（规范化后）查绑定；不存在返回 `NOT_FOUND` |
| `resolve_domain_theme_route` | 是 | 按请求域名解析命中的启用绑定，规则与线上路由一致（忽略大小写/端口，取逗号前首段）；未命中返回 `matched=false` |
| `create_domain_theme_route` | 否 | 追加绑定；域名规范化后与现有任意绑定（含停用）重复返回 `CONFLICT` |
| `update_domain_theme_route` | 否 | 按输入域名定位并整体替换绑定；新域名与其它绑定重复返回 `CONFLICT`，定位不到返回 `NOT_FOUND` |
| `delete_domain_theme_route` | 否 | 按输入域名删除绑定，返回 `{deleted:true, domain}`；不存在返回 `NOT_FOUND` |

## 约定

- 域名规范化沿用 `DomainThemeRouteMatcher.normalizeRequestDomain`（去端口、小写、`https://` 前缀兼容、逗号分隔取首段）；`themeName`、`menuName` 去除首尾空白，`menuName`/`remark` 空串写为 `null`，`enabled` 缺省为 `true`。写入时的 `domain` 为规范化后的域名。
- 绑定保存在插件设置 `routes` 分组（`DomainThemeRouteSettings.bindings`）。写入路径由 `DomainThemeRouteServiceImpl.saveRoutes` 完成：读取插件 ConfigMap（`pluginContext.getConfigMapName()`），只替换 `routes` 键，保留其它设置分组；ConfigMap 不存在时创建。
- 同一域名在 `bindings` 中只允许出现一条（包含停用项），匹配时取启用项；更新允许把域名改到新值（相当于改绑）。
- 未校验 `themeName`/`menuName` 是否真实存在：主题不存在时线上会回退激活主题，菜单不存在时回退主题原生主菜单（与现有过滤器行为一致），避免在 MCP 侧引入与运行期不一致的额外约束。
- 错误映射沿用 `McpToolSupport`：`ResponseStatusException` 按状态码映射（400→`INVALID_ARGUMENT`、404→`NOT_FOUND`、409→`CONFLICT`、403→`FORBIDDEN`），超时→`TOOL_TIMEOUT`，其他→`INTERNAL`（不泄漏异常正文）。
- 权限由 MCP Server 统一控制，插件内使用 `Mono.just(true)` 占位。

## 验证

```bash
./gradlew test --tests 'site.muyin.domainthemerouter.*' -q -x processResources -x processUiResources
```

`classes` 依赖 `processUiResources`（前端构建），本地只跑 Java 测试时需跳过。
