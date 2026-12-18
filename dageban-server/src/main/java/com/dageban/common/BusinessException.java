package com.dageban.common;

public class BusinessException extends RuntimeException {
    private final ErrorCode error;
    private final Object data;

    public BusinessException(ErrorCode error) {
        this(error, error.message(), null);
    }

    public BusinessException(ErrorCode error, String message) {
        this(error, message, null);
    }

    public BusinessException(ErrorCode error, String message, Object data) {
        super(message);
        this.error = error;
        this.data = data;
    }

    public ErrorCode error() {
        return error;
    }

    public Object data() {
        return data;
    }
}
