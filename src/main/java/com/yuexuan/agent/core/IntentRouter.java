package com.yuexuan.agent.core;

import com.yuexuan.agent.api.dto.IntentResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * 意图路由（Agent 入口的"分诊台"）
 *
 * 三层兜底，这是生产环境的必备设计：
 *   1. 模型结构化输出（主路径）
 *   2. 置信度 < 0.7 → 关键词规则
 *   3. 还不确定 → OTHER，让用户澄清
 *
 * 为什么不直接让模型自己决定调哪个工具（纯 ReAct）：
 *   退款是资损流程，边界必须由代码控制，模型只负责"理解意图"，不负责"决定能不能退"。
 */
@Slf4j
@Service
public class IntentRouter {

    private final ChatClient rawChatClient;

    public IntentRouter(@Qualifier("rawChatClient") ChatClient rawChatClient) {
        this.rawChatClient = rawChatClient;
    }

    private static final double CONFIDENCE_THRESHOLD = 0.7;

    public IntentResult route(String question) {
        // ---------- 第一层：模型结构化输出 ----------
        try {
            IntentResult result = rawChatClient.prompt()
                    .system(PromptTemplates.INTENT_PROMPT)
                    .user(question)
                    .call()
                    .entity(IntentResult.class);

            if (result != null && result.getIntent() != null
                    && result.getConfidence() != null
                    && result.getConfidence() >= CONFIDENCE_THRESHOLD) {
                log.debug("[Intent] 模型识别: {} ({})", result.getIntent(), result.getConfidence());
                return result;
            }
            log.debug("[Intent] 置信度不足，走关键词兜底: {}", result);
        } catch (Exception e) {
            // 模型返回的不是合法 JSON、或者超时，都会走到这里
            log.warn("[Intent] 模型识别失败，降级关键词规则: {}", e.getMessage());
        }

        // ---------- 第二层：关键词规则 ----------
        return keywordFallback(question);
    }

    /**
     * 关键词兜底
     * 注意判定顺序：先判"有没有明确动作意向"，再判是不是问规则。
     * 因为"我要退货，运费谁出"这种句子两类词都命中，动作意向优先。
     */
    private IntentResult keywordFallback(String question) {
        if (question == null || question.isBlank()) {
            return IntentResult.of("OTHER", 0.3, "空问题");
        }
        String q = question.toLowerCase();

        // 明确动作意向 -> REFUND
        boolean actionVerb = q.contains("我要退") || q.contains("帮我退")
                || q.contains("申请退") || q.contains("我要退款") || q.contains("退掉");
        if (actionVerb) {
            return IntentResult.of("REFUND", 0.8, "关键词命中：明确退货动作");
        }

        // 询问规则 / 费用 -> POLICY
        boolean askWord = q.contains("谁出") || q.contains("怎么算") || q.contains("能不能")
                || q.contains("多久") || q.contains("规定") || q.contains("政策")
                || q.contains("怎么开") || q.contains("保修") || q.contains("运费")
                || q.contains("七天") || q.contains("无理由");
        boolean returnWord = q.contains("退") || q.contains("换") || q.contains("售后");
        if (askWord && returnWord) {
            return IntentResult.of("POLICY", 0.75, "关键词命中：询问售后规则");
        }

        // 订单号 / 物流 -> ORDER
        if (q.matches(".*sn\\d+.*") || q.contains("订单") || q.contains("物流")
                || q.contains("发货") || q.contains("到哪")) {
            return IntentResult.of("ORDER", 0.75, "关键词命中：订单物流");
        }

        return IntentResult.of("OTHER", 0.4, "关键词未命中");
    }
}
