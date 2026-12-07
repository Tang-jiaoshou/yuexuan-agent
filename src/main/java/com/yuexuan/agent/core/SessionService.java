package com.yuexuan.agent.core;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yuexuan.agent.common.BizException;
import com.yuexuan.agent.domain.ChatSession;
import com.yuexuan.agent.mapper.ChatSessionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 会话服务
 *
 * 唯一职责：保证 sessionId 不会被冒用。
 * 事故复盘：之前服务端直接信任前端传来的 sessionId 去取上下文，
 * 只要拿到别人的 sessionId 就能读到别人的订单，属于越权。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SessionService {

    private final ChatSessionMapper chatSessionMapper;

    /**
     * 创建会话，把 sessionId 和 userId 绑死
     */
    public String createSession(Long userId) {
        ChatSession session = new ChatSession();
        session.setSessionId(UUID.randomUUID().toString().replace("-", ""));
        session.setUserId(userId);
        session.setCreatedAt(LocalDateTime.now());
        chatSessionMapper.insert(session);
        return session.getSessionId();
    }

    /**
     * 校验会话归属，不属于当前用户直接 403
     */
    public void assertOwner(String sessionId, Long userId) {
        ChatSession session = chatSessionMapper.selectOne(
                new LambdaQueryWrapper<ChatSession>().eq(ChatSession::getSessionId, sessionId));
        if (session == null) {
            throw new BizException(404, "会话不存在，请重新创建");
        }
        if (!session.getUserId().equals(userId)) {
            // 这一行就是串话事故的直接修复点
            log.warn("[Session] 越权访问 sessionId={}, 实际用户={}, 请求用户={}",
                    sessionId, session.getUserId(), userId);
            throw new BizException(403, "无权访问该会话");
        }
    }

    /**
     * 存储用的会话标识：userId + sessionId
     * 这样 Redis key 层面就做了隔离，多一层保险
     */
    public String memoryId(Long userId, String sessionId) {
        return userId + ":" + sessionId;
    }
}
