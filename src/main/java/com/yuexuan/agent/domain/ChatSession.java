package com.yuexuan.agent.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 会话
 *
 * 存在的唯一目的：校验 sessionId 的归属。
 * 之前出过串话事故，就是服务端直接信任前端传的 sessionId。
 */
@Data
@TableName("t_chat_session")
public class ChatSession {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String sessionId;

    private Long userId;

    private LocalDateTime createdAt;
}
