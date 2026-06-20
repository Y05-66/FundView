package com.fundanalysis.api.web;

import lombok.Getter;

/**
 * 业务异常
 * <p>用于业务逻辑校验失败时抛出，GlobalExceptionHandler 会将其转换为 400 响应</p>
 */
@Getter
public class BusinessException extends RuntimeException {

    private final int code;

    public BusinessException(String message) {
        super(message);
        this.code = 400;
    }

    public BusinessException(int code, String message) {
        super(message);
        this.code = code;
    }
}
