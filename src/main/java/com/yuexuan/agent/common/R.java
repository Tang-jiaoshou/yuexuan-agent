package com.yuexuan.agent.common;

import lombok.Data;

/**
 * 统一返回结构
 * 为什么要有：接口异常没有统一返回的话，前端要写一堆判断，排查也没法定位
 */
@Data
public class R<T> {

    private int code;
    private String msg;
    private T data;

    public static <T> R<T> ok(T data) {
        R<T> r = new R<>();
        r.code = 0;
        r.msg = "ok";
        r.data = data;
        return r;
    }

    public static <T> R<T> fail(int code, String msg) {
        R<T> r = new R<>();
        r.code = code;
        r.msg = msg;
        return r;
    }
}
