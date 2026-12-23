package com.fundanalysis.api.web;

import com.fundanalysis.api.dto.ApiResponse;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 全局异常处理器
 *
 * <p>统一捕获并处理所有异常，将其转换为标准的 {@link ApiResponse} 格式返回。
 * 确保 API 接口在任何异常情况下都能返回结构化的错误响应。</p>
 *
 * <p>处理的异常类型：</p>
 * <ul>
 *   <li>{@link BusinessException} — 业务异常，返回 400</li>
 *   <li>{@link MethodArgumentNotValidException} — 参数校验失败，返回 400</li>
 *   <li>{@link BindException} — 参数绑定失败，返回 400</li>
 *   <li>{@link ConstraintViolationException} — 约束违反，返回 400</li>
 *   <li>{@link ResourceNotFoundException} — 资源不存在，返回 404</li>
 *   <li>{@link IllegalArgumentException} — 非法参数，返回 400</li>
 *   <li>{@link NumberFormatException} — 数字格式错误，返回 400</li>
 *   <li>{@link Exception} — 未知异常，返回 500</li>
 * </ul>
 *
 * @see ApiResponse 统一响应格式
 * @see BusinessException 业务异常
 * @see ResourceNotFoundException 资源不存在异常
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 处理业务异常
     *
     * @param e 业务异常
     * @return 错误响应（400）
     */
    @ExceptionHandler(BusinessException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiResponse<Void> handleBusinessException(BusinessException e) {
        log.warn("Business exception: {}", e.getMessage());
        return ApiResponse.error(e.getCode(), e.getMessage());
    }

    /**
     * 处理参数校验异常（@Valid 注解触发）
     *
     * @param e 参数校验异常
     * @return 包含字段级错误消息的错误响应（400）
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiResponse<Void> handleValidationException(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(error -> translateFieldName(error.getField()) + error.getDefaultMessage())
                .reduce((a, b) -> a + "；" + b)
                .orElse("参数验证失败");
        log.warn("Validation exception: {}", message);
        return ApiResponse.error(400, message);
    }

    /**
     * 处理参数绑定异常（GET 请求参数类型不匹配）
     *
     * @param e 参数绑定异常
     * @return 包含字段级错误消息的错误响应（400）
     */
    @ExceptionHandler(BindException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiResponse<Void> handleBindException(BindException e) {
        String message = e.getFieldErrors().stream()
                .map(error -> translateFieldName(error.getField()) + error.getDefaultMessage())
                .reduce((a, b) -> a + "；" + b)
                .orElse("参数绑定失败");
        return ApiResponse.error(400, message);
    }

    /**
     * 处理约束违反异常（@Validated 注解触发）
     *
     * @param e 约束违反异常
     * @return 错误响应（400）
     */
    @ExceptionHandler(ConstraintViolationException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiResponse<Void> handleConstraintViolation(ConstraintViolationException e) {
        return ApiResponse.error(400, e.getMessage());
    }

    /**
     * 处理资源不存在异常
     *
     * @param e 资源不存在异常
     * @return 错误响应（404）
     */
    @ExceptionHandler(ResourceNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ApiResponse<Void> handleNotFound(ResourceNotFoundException e) {
        log.warn("Resource not found: {}", e.getMessage());
        return ApiResponse.error(404, e.getMessage());
    }

    /**
     * 处理非法参数异常
     *
     * @param e 非法参数异常
     * @return 错误响应（400）
     */
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiResponse<Void> handleIllegalArgument(IllegalArgumentException e) {
        log.warn("Illegal argument: {}", e.getMessage());
        return ApiResponse.error(400, e.getMessage());
    }

    /**
     * 处理数字格式异常
     *
     * @param e 数字格式异常
     * @return 错误响应（400）
     */
    @ExceptionHandler(NumberFormatException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ApiResponse<Void> handleNumberFormat(NumberFormatException e) {
        log.warn("Number format error: {}", e.getMessage());
        return ApiResponse.error(400, "参数格式错误: " + e.getMessage());
    }

    /**
     * 处理静态资源不存在异常
     *
     * <p>访问不存在的静态资源（如根路径、favicon.ico）时抛出，返回 404
     * 而非落入兜底逻辑返回 500，避免浏览器控制台出现无意义的 500 报错。</p>
     *
     * @param e 静态资源不存在异常
     * @return 错误响应（404）
     */
    @ExceptionHandler(NoResourceFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public ApiResponse<Void> handleNoResourceFound(NoResourceFoundException e) {
        log.debug("Static resource not found: {}", e.getResourcePath());
        return ApiResponse.error(404, "资源不存在");
    }

    /**
     * 处理未知异常（兜底）
     *
     * <p>记录错误日志并返回通用错误消息，包含错误码便于排查。</p>
     *
     * @param e 未知异常
     * @return 错误响应（500），包含错误追踪码
     */
    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public ApiResponse<Void> handleException(Exception e) {
        String traceId = java.util.UUID.randomUUID().toString().substring(0, 8);
        log.error("Unexpected error [{}]", traceId, e);
        return ApiResponse.error(500, "系统内部错误，如持续出现请联系客服（错误码: " + traceId + "）");
    }

    /**
     * 将英文字段名翻译为中文标签
     */
    private String translateFieldName(String field) {
        if (field == null) return "";
        return switch (field) {
            case "fundCode" -> "基金代码：";
            case "fundName" -> "基金名称：";
            case "username" -> "用户名：";
            case "password" -> "密码：";
            case "nickname" -> "昵称：";
            case "amount" -> "金额：";
            case "shares" -> "份额：";
            case "initialBalance" -> "初始资金：";
            case "purchaseAmount" -> "买入金额：";
            default -> field + "：";
        };
    }
}