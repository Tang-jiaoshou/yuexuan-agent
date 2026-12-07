package com.yuexuan.agent.api;

import com.yuexuan.agent.common.R;
import com.yuexuan.agent.core.AgentOrchestrator;
import com.yuexuan.agent.core.SessionService;
import com.yuexuan.agent.api.dto.ChatRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;

/**
 * C 端对话接口
 *
 * 真实项目这里应该是 JWT 解析出 userId，这里为了能直接 curl 测试，
 * 用 X-User-Id 请求头模拟。生产环境必须换成 JWT。
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ChatController {

    private final AgentOrchestrator orchestrator;
    private final SessionService sessionService;

    /** 创建会话 */
    @PostMapping("/session")
    public R<Map<String, String>> createSession(@RequestHeader("X-User-Id") Long userId) {
        String sessionId = sessionService.createSession(userId);
        return R.ok(Map.of("sessionId", sessionId));
    }

    /** 流式对话（SSE） */
    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestHeader("X-User-Id") Long userId,
                             @Valid @RequestBody ChatRequest request) {
        return orchestrator.chatStream(userId, request.getSessionId(), request.getQuestion());
    }

    /** 同步对话（调试用） */
    @PostMapping("/chat")
    public R<String> chat(@RequestHeader("X-User-Id") Long userId,
                          @Valid @RequestBody ChatRequest request) {
        return R.ok(orchestrator.chat(userId, request.getSessionId(), request.getQuestion()));
    }
}
