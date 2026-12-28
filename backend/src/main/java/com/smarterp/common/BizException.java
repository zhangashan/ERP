package com.smarterp.common;

import lombok.Getter;

@Getter
public class BizException extends RuntimeException {
    private final ErrorCode errorCode;
    private final Object data;

    public BizException(ErrorCode errorCode, String message) {
        this(errorCode, message, null);
    }

    public BizException(ErrorCode errorCode, String message, Object data) {
        super(message == null ? errorCode.getMessage() : message);
        this.errorCode = errorCode;
        this.data = data;
    }

    public static BizException of(ErrorCode c) { return new BizException(c, null); }
    public static BizException of(ErrorCode c, String m) { return new BizException(c, m); }
    public static BizException of(ErrorCode c, String m, Object data) { return new BizException(c, m, data); }
    public static BizException bad(String m) { return of(ErrorCode.BAD_REQUEST, m); }
    public static BizException notFound(String m) { return of(ErrorCode.NOT_FOUND, m); }
    public static BizException state(String m) { return of(ErrorCode.INVALID_STATE, m); }
    public static BizException ref(String m) { return of(ErrorCode.REFERENCED, m); }
    public static BizException dup(String m) { return of(ErrorCode.DUPLICATE, m); }
    public static BizException stock(String m) { return of(ErrorCode.INSUFFICIENT_STOCK, m); }
}
