package com.fundanalysis.api.dto;

import java.util.UUID;

/**
 * 统一 API 响应包装类
 * <p>
 * 基金分析系统中所有 REST API 接口统一使用的响应格式。
 * 采用 Java record 定义，天然不可变且线程安全。
 * 前端通过判断 {@code code} 字段来区分请求是否成功，
 * 并通过 {@code traceId} 实现请求链路追踪，方便问题排查。
 * </p>
 * <p>
 * 响应结构示例：
 * <pre>
 * {
 *   "code": 200,
 *   "message": "success",
 *   "data": { ... },
 *   "timestamp": 1717680000000,
 *   "traceId": "a1b2c3d4e5f6g7h8"
 * }
 * </pre>
 * </p>
 *
 * @param <T> 响应数据的类型，泛型设计使得同一包装类可用于任意数据类型
 */
public record ApiResponse<T>(
        /** 响应状态码，200 表示成功，4xx 表示客户端错误，5xx 表示服务端错误 */
        int code,
        /** 响应消息，成功时默认为 "success"，失败时包含错误描述 */
        String message,
        /** 响应数据，成功时包含业务数据，失败时为 null */
        T data,
        /** 响应时间戳（毫秒），用于前端判断响应时效性 */
        long timestamp,
        /** 请求追踪 ID，用于日志排查和链路追踪 */
        String traceId
) {

    /**
     * 创建成功的响应（使用默认消息 "success"）
     * <p>
     * 适用于绝大多数成功场景，无需自定义消息时使用。
     * </p>
     *
     * @param <T>  响应数据类型
     * @param data 响应业务数据，可以是任意对象
     * @return 包装后的成功响应对象，状态码为 200
     */
    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(200, "success", data,
                System.currentTimeMillis(), generateTraceId());
    }

    /**
     * 创建成功的响应（使用自定义消息）
     * <p>
     * 适用于需要向客户端返回特定提示信息的成功场景，
     * 例如"操作成功，请稍后查看"等业务提示。
     * </p>
     *
     * @param <T>     响应数据类型
     * @param message 自定义成功消息
     * @param data    响应业务数据
     * @return 包装后的成功响应对象，状态码为 200
     */
    public static <T> ApiResponse<T> ok(String message, T data) {
        return new ApiResponse<>(200, message, data,
                System.currentTimeMillis(), generateTraceId());
    }

    /**
     * 创建错误响应（指定错误码和消息）
     * <p>
     * 适用于需要返回特定 HTTP 错误码的场景，例如：
     * <ul>
     *   <li>400 - 请求参数错误（对应 {@link com.fundanalysis.api.exception.BusinessException}）</li>
     *   <li>401 - 未认证</li>
     *   <li>404 - 资源不存在（对应 {@link com.fundanalysis.api.exception.ResourceNotFoundException}）</li>
     *   <li>500 - 服务端内部错误</li>
     * </ul>
     * </p>
     *
     * @param code    错误状态码
     * @param message 错误描述信息
     * @param <T>     响应数据类型（错误响应中 data 为 null）
     * @return 包装后的错误响应对象
     */
    public static <T> ApiResponse<T> error(int code, String message) {
        return new ApiResponse<>(code, message, null,
                System.currentTimeMillis(), generateTraceId());
    }

    /**
     * 创建错误响应（默认状态码 500，服务端内部错误）
     * <p>
     * 适用于未捕获异常等通用错误场景，自动使用 500 作为错误码。
     * 在 {@link com.fundanalysis.api.exception.GlobalExceptionHandler} 中被调用。
     * </p>
     *
     * @param message 错误描述信息
     * @param <T>     响应数据类型
     * @return 包装后的错误响应对象，状态码为 500
     */
    public static <T> ApiResponse<T> error(String message) {
        return error(500, message);
    }

    /**
     * 生成请求追踪 ID
     * <p>
     * 基于 UUID 生成 16 位的追踪标识符。去掉了 UUID 中的横线并截取前 16 个字符，
     * 既保证了唯一性又保持了较短的长度，便于在日志和前端中展示。
     * </p>
     *
     * @return 16 位追踪 ID 字符串
     */
    private static String generateTraceId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }
}
