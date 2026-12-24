package site.muyin.domainthemerouter.mcp;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import run.halo.mcpserver.api.McpToolAnnotations;
import run.halo.mcpserver.api.McpToolDefinition;
import run.halo.mcpserver.api.McpToolException;
import run.halo.mcpserver.api.McpToolResult;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;

/**
 * 域名主题路由插件的授权由 Halo MCP Server 的访问密钥与逐工具授权控制；
 * 这里保留统一入口，便于后续接入插件级授权检查。
 */
final class McpToolSupport {
    McpToolDefinition tool(String name, String title, String description, boolean readOnly,
                           boolean idempotent, Map<String, Object> input, Map<String, Object> output,
                           Function<Map<String, Object>, Mono<Map<String, Object>>> handler) {
        return McpToolDefinition.builder().name(name).title(title).description(description)
                .displayTitle(title).displayDescription(description).inputSchema(input).outputSchema(output)
                .annotations(new McpToolAnnotations(readOnly, !readOnly && !name.startsWith("create_"),
                        readOnly || idempotent, false, title))
                .permission(invocation -> Mono.just(true))
                .handler(invocation -> Mono.defer(() -> {
                    McpSchemas.validate(input, invocation.arguments());
                    return handler.apply(invocation.arguments());
                }).switchIfEmpty(Mono.error(new McpToolException("NOT_FOUND", "记录不存在")))
                        .map(McpToolResult::success)
                        .subscribeOn(Schedulers.boundedElastic()).timeout(Duration.ofMillis(4500))
                        .onErrorResume(error -> Mono.just(error(error, !readOnly))))
                .build();
    }

    static <T> Mono<T> required(Mono<T> value) {
        return value.switchIfEmpty(Mono.error(new McpToolException("NOT_FOUND", "记录不存在")));
    }

    static McpToolResult error(Throwable error, boolean write) {
        if (error instanceof McpToolException tool) return McpToolResult.error(tool.code(), tool.getMessage());
        if (error instanceof TimeoutException) return McpToolResult.error("TOOL_TIMEOUT", write
                ? "写入结果尚未确认，请先查询记录" : "查询超时，请缩小筛选范围");
        if (error instanceof OptimisticLockingFailureException) return McpToolResult.error("CONFLICT", "记录已变化，请重新读取");
        if (error instanceof AccessDeniedException) return McpToolResult.error("FORBIDDEN", "操作无权限");
        if (error instanceof IllegalArgumentException invalid) return McpToolResult.error("INVALID_ARGUMENT",
                invalid.getMessage() == null || invalid.getMessage().isBlank() ? "参数格式、范围或精度无效" : invalid.getMessage());
        if (error instanceof java.time.DateTimeException || error instanceof ArithmeticException) {
            return McpToolResult.error("INVALID_ARGUMENT", "参数格式、范围或精度无效");
        }
        if (error instanceof ResponseStatusException status) {
            String code = switch (status.getStatusCode().value()) {
                case 400, 422 -> "INVALID_ARGUMENT";
                case 401, 403 -> "FORBIDDEN";
                case 404 -> "NOT_FOUND";
                case 409 -> "CONFLICT";
                default -> "INTERNAL";
            };
            return McpToolResult.error(code, status.getReason());
        }
        return McpToolResult.error("INTERNAL", write ? "操作失败，请查询记录；可能存在部分写入" : "域名查询失败");
    }
}
