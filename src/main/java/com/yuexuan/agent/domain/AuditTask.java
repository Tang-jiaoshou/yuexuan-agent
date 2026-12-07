package com.yuexuan.agent.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 人工审核任务（高风险退款才会产生）
 */
@Data
@TableName("t_audit_task")
public class AuditTask {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long refundId;

    private Long userId;

    private String sessionId;

    /** LOW / MEDIUM / HIGH */
    private String riskLevel;

    /** 为什么转人工，例如「高额退款申请：¥1580.00 (≥ ¥500)」 */
    private String triggerReason;

    /** PENDING / APPROVED / REJECTED */
    private String status;

    private String remark;

    private LocalDateTime createdAt;

    private LocalDateTime decidedAt;
}
