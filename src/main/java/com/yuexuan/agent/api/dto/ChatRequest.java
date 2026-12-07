package com.yuexuan.agent.api.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 对话请求
 * 注意：userId 不在这里，从请求头 / JWT 里取，避免被前端伪造
 */
@Data
public class ChatRequest {

    @NotBlank(message = "sessionId 不能为空")
    private String sessionId;

    @NotBlank(message = "问题不能为空")
    private String question;
}
