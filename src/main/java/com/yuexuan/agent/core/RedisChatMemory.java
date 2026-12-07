package com.yuexuan.agent.core;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 基于 Redis 的会话记忆
 *
 * 为什么自己实现：Spring AI 自带的是 InMemoryChatMemory，服务一重启上下文就没了，
 * 而且多实例部署时各存各的，必须外置到 Redis。
 *
 * key 设计：chat:mem:{userId}:{sessionId}
 *   —— 为什么带 userId：从存储层就做隔离，就算 sessionId 泄漏也读不到别人的上下文
 */
@Slf4j
@RequiredArgsConstructor
public class RedisChatMemory implements ChatMemory {

    private static final String KEY_PREFIX = "chat:mem:";
    private static final Duration TTL = Duration.ofDays(7);
    private static final int MAX_MESSAGES = 20;   // 窗口 20 条，约 10 轮

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    private String key(String conversationId) {
        return KEY_PREFIX + conversationId;
    }

    @Override
    public void add(String conversationId, List<Message> messages) {
        try {
            String k = key(conversationId);
            List<Map<String, String>> all = read(k);
            for (Message m : messages) {
                Map<String, String> item = new HashMap<>();
                item.put("type", m.getMessageType().getValue());
                item.put("text", m.getText());
                all.add(item);
            }
            // 只保留最近 MAX_MESSAGES 条，防止上下文无限增长
            if (all.size() > MAX_MESSAGES) {
                all = new ArrayList<>(all.subList(all.size() - MAX_MESSAGES, all.size()));
            }
            redis.opsForValue().set(k, objectMapper.writeValueAsString(all), TTL);
        } catch (Exception e) {
            // 记忆写失败不能影响主流程，降级成无记忆继续对话
            log.warn("[ChatMemory] 写入失败，降级为无记忆: {}", e.getMessage());
        }
    }

    @Override
    public List<Message> get(String conversationId, int lastN) {
        try {
            List<Map<String, String>> all = read(key(conversationId));
            int from = Math.max(0, all.size() - lastN);
            List<Message> result = new ArrayList<>();
            for (Map<String, String> item : all.subList(from, all.size())) {
                String type = item.get("type");
                String text = item.get("text");
                if ("user".equals(type)) {
                    result.add(new UserMessage(text));
                } else if ("assistant".equals(type)) {
                    result.add(new AssistantMessage(text));
                }
            }
            return result;
        } catch (Exception e) {
            log.warn("[ChatMemory] 读取失败，按空上下文处理: {}", e.getMessage());
            return List.of();
        }
    }

    @Override
    public void clear(String conversationId) {
        redis.delete(key(conversationId));
    }

    private List<Map<String, String>> read(String key) throws Exception {
        String json = redis.opsForValue().get(key);
        if (json == null || json.isBlank()) {
            return new ArrayList<>();
        }
        return objectMapper.readValue(json, new TypeReference<List<Map<String, String>>>() {
        });
    }
}
