package com.yuexuan.agent.core;

import com.yuexuan.agent.api.dto.IntentResult;
import com.yuexuan.agent.rag.PolicyQaService;
import com.yuexuan.agent.tool.OrderTools;
import com.yuexuan.agent.tool.RefundTools;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.AbstractChatMemoryAdvisor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Agent 编排器 —— 整个项目的核心
 *
 * 架构：确定性路由 + 分支内模型自主工具调用
 *   question
 *     -> IntentRouter（模型结构化输出 + 规则兜底）
 *     -> 按意图取业务上下文（订单/政策/退货）
 *     -> ChatClient 流式生成（带会话记忆）
 *
 * 为什么不写成一个大的 ReAct 循环：
 *   退款是资损流程，每一步都要可复现、可审计。
 *   纯 ReAct 由模型决定下一步，出错时日志里只有一堆工具调用，根本没法复盘。
 */
@Slf4j
@Service
public class AgentOrchestrator {

    private static final Pattern ORDER_SN = Pattern.compile("SN\\d+", Pattern.CASE_INSENSITIVE);

    private final ChatClient chatClient;
    private final IntentRouter intentRouter;
    private final SessionService sessionService;
    private final PolicyQaService policyQaService;
    private final OrderTools orderTools;
    private final RefundTools refundTools;

    public AgentOrchestrator(@Qualifier("chatClient") ChatClient chatClient,
                             IntentRouter intentRouter,
                             SessionService sessionService,
                             PolicyQaService policyQaService,
                             OrderTools orderTools,
                             RefundTools refundTools) {
        this.chatClient = chatClient;
        this.intentRouter = intentRouter;
        this.sessionService = sessionService;
        this.policyQaService = policyQaService;
        this.orderTools = orderTools;
        this.refundTools = refundTools;
    }

    /**
     * 流式对话
     */
    public SseEmitter chatStream(Long userId, String sessionId, String question) {
        // 第一道：会话归属校验（防串话 / 越权）
        sessionService.assertOwner(sessionId, userId);
        String memoryId = sessionService.memoryId(userId, sessionId);

        SseEmitter emitter = new SseEmitter(180_000L);

        try {
            IntentResult intent = intentRouter.route(question);
            String context = buildContext(intent.getIntent(), userId, sessionId, question);
            String prompt = buildPrompt(question, context);

            Flux<String> flux = chatClient.prompt()
                    .user(prompt)
                    // userId / sessionId 放 ToolContext，模型填不了，也就伪造不了
                    .toolContext(Map.of("userId", userId, "sessionId", sessionId))
                    .tools(orderTools, refundTools)
                    .advisors(a -> a.param(
                            AbstractChatMemoryAdvisor.CHAT_MEMORY_CONVERSATION_ID_KEY, memoryId))
                    .stream()
                    .content();

            flux.subscribe(
                    chunk -> {
                        try {
                            emitter.send(chunk);
                        } catch (IOException | IllegalStateException e) {
                            log.debug("[Chat] 客户端已断开: {}", e.getMessage());
                        }
                    },
                    err -> {
                        log.error("[Chat] 生成失败", err);
                        emitter.completeWithError(err);
                    },
                    emitter::complete);
        } catch (Exception e) {
            log.error("[Chat] 编排失败", e);
            emitter.completeWithError(e);
        }
        return emitter;
    }

    /**
     * 同步对话（方便用 curl 验证，不需要前端）
     */
    public String chat(Long userId, String sessionId, String question) {
        sessionService.assertOwner(sessionId, userId);
        String memoryId = sessionService.memoryId(userId, sessionId);

        IntentResult intent = intentRouter.route(question);
        String context = buildContext(intent.getIntent(), userId, sessionId, question);

        return chatClient.prompt()
                .user(buildPrompt(question, context))
                .toolContext(Map.of("userId", userId, "sessionId", sessionId))
                .tools(orderTools, refundTools)
                .advisors(a -> a.param(
                        AbstractChatMemoryAdvisor.CHAT_MEMORY_CONVERSATION_ID_KEY, memoryId))
                .call()
                .content();
    }

    /**
     * 按意图准备业务数据
     * 注意：这里是「代码决定调哪个能力」，保证可控；模型只负责把结果转述成客服口吻
     */
    private String buildContext(String intent, Long userId, String sessionId, String question) {
        if (intent == null) {
            return "";
        }
        switch (intent) {
            case "POLICY" -> {
                PolicyQaService.RagResult rag = policyQaService.retrieve(question);
                if (!rag.hit()) {
                    return "【检索结果】没有检索到相关政策资料。"
                            + "请如实告知用户需要转人工确认，不要自己编政策。";
                }
                StringBuilder sb = new StringBuilder("【参考资料】\n");
                sb.append(rag.context());
                return sb.toString();
            }
            case "ORDER" -> {
                String orderSn = extractOrderSn(question);
                ToolContext ctx = new ToolContext(Map.of("userId", userId, "sessionId", sessionId));
                String data = orderTools.queryOrder(orderSn, ctx);
                return "【业务数据】\n" + data;
            }
            case "REFUND" -> {
                String orderSn = extractOrderSn(question);
                ToolContext ctx = new ToolContext(Map.of("userId", userId, "sessionId", sessionId));
                String eligibility = refundTools.checkRefundEligibility(orderSn, ctx);
                return "【业务数据】\n" + eligibility
                        + "\n如果结论是不能退，就把原因解释清楚，不要引导用户继续提交；"
                        + "如果能退，告诉用户退款金额和后续流程。";
            }
            default -> {
                return "";
            }
        }
    }

    private String buildPrompt(String question, String context) {
        if (context == null || context.isBlank()) {
            return question;
        }
        return context + "\n\n【用户问题】\n" + question;
    }

    /**
     * 从自然语言里抽订单号，抽不到返回空串（工具会退化成查最近一单）
     */
    private String extractOrderSn(String question) {
        if (question == null) {
            return "";
        }
        Matcher m = ORDER_SN.matcher(question);
        return m.find() ? m.group().toUpperCase() : "";
    }
}
