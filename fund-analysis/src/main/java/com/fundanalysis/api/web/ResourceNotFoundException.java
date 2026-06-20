package com.fundanalysis.api.web;

/**
 * 资源未找到异常
 * <p>当请求的资源不存在时抛出，GlobalExceptionHandler 会将其转换为 404 响应</p>
 */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }

    public ResourceNotFoundException(String resource, String identifier) {
        super(resource + " not found: " + identifier);
    }
}
