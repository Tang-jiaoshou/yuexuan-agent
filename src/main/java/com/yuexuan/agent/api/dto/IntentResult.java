package com.yuexuan.agent.api.dto;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 意图识别结果
 *
 * 为什么要带 confidence：给模型一个"我不确定"的出口。
 * 没有置信度，模型只能硬猜，误判也没法兜底。
 */
@Data
@NoArgsConstructor
public class IntentResult {

    /** ORDER / POLICY / REFUND / OTHER */
    private String intent;

    /** 0~1，低于 0.7 走关键词兜底 */
    private Double confidence;

    private String reason;

    public static IntentResult of(String intent, double confidence, String reason) {
        IntentResult r = new IntentResult();
        r.intent = intent;
        r.confidence = confidence;
        r.reason = reason;
        return r;
    }
}
