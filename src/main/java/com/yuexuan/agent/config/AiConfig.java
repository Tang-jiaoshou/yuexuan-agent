package com.yuexuan.agent.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yuexuan.agent.core.PromptTemplates;
import com.yuexuan.agent.core.RedisChatMemory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 大模型相关 Bean 配置
 *
 * 这里有两个 ChatClient，为什么要分开：
 *  - rawChatClient：不带会话记忆，专门用于意图识别。分类任务不需要历史上下文，
 *    带上历史反而会干扰判断（用户上一轮说退货，这一轮问运费，容易被带偏）。
 *  - chatClient：带会话记忆，用于生成回复。
 */
@Configuration
public class AiConfig {

    @Bean
    public ChatMemory chatMemory(StringRedisTemplate redis, ObjectMapper objectMapper) {
        return new RedisChatMemory(redis, objectMapper);
    }

    /**
     * 意图识别用的 ChatClient：无记忆、低温度
     */
    @Bean("rawChatClient")
    public ChatClient rawChatClient(ChatModel chatModel) {
        return ChatClient.builder(chatModel).build();
    }

    /**
     * 生成回复用的 ChatClient：带记忆 + 统一人设
     */
    @Bean("chatClient")
    @Primary
    public ChatClient chatClient(ChatModel chatModel, ChatMemory chatMemory) {
        return ChatClient.builder(chatModel)
                .defaultSystem(PromptTemplates.SYSTEM_PROMPT)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
                .build();
    }
}
