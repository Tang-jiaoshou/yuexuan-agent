package com.yuexuan.agent.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 退款申请
 *
 * 状态机：
 * SUBMITTED -> AUTO_APPROVED                 （小额自动通过）
 * SUBMITTED -> PENDING_REVIEW -> APPROVED/REJECTED   （高风险转人工）
 * APPROVED  -> REFUNDING -> REFUNDED
 */
@Data
@TableName("t_refund_apply")
public class RefundApply {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long orderId;

    private Long userId;

    private BigDecimal amount;

    private String reason;

    private String status;

    /** LOW / MEDIUM / HIGH */
    private String riskLevel;

    private String riskReason;

    private String reviewedBy;

    private LocalDateTime reviewedAt;

    private LocalDateTime createdAt;
}
