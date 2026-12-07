package com.yuexuan.agent.common;

/**
 * 业务异常
 * 用来区分「业务规则不满足」和「系统异常」，前者给用户看，后者记日志
 */
public class BizException extends RuntimeException {

    private final int code;

    public BizException(String message) {
        this(400, message);
    }

    public BizException(int code, String message) {
        super(message);
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}
