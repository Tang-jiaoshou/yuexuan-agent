package com.yuexuan.agent.common;

import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理
 * 作用：所有接口异常统一转成 R 结构，避免直接把堆栈抛给前端
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BizException.class)
    public R<Void> handleBiz(BizException e) {
        log.warn("[业务异常] {}", e.getMessage());
        return R.fail(e.getCode(), e.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public R<Void> handleOther(Exception e) {
        // 系统异常要记完整堆栈，前端只看到一句话
        log.error("[系统异常]", e);
        return R.fail(500, "系统繁忙，请稍后再试");
    }
}
