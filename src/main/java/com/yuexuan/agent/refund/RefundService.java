package com.yuexuan.agent.refund;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yuexuan.agent.common.BizException;
import com.yuexuan.agent.domain.AuditTask;
import com.yuexuan.agent.domain.Order;
import com.yuexuan.agent.domain.RefundApply;
import com.yuexuan.agent.mapper.AuditTaskMapper;
import com.yuexuan.agent.mapper.OrderMapper;
import com.yuexuan.agent.mapper.RefundApplyMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 退款申请服务
 *
 * 三个重点：
 *  1. 幂等：Redis SETNX 挡高频重复提交，数据库唯一索引兜底
 *  2. 风险分级：金额 / 频次 / 类目
 *  3. 状态机：小额自动通过，高风险挂起等人工
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefundService {

    private final OrderMapper orderMapper;
    private final RefundApplyMapper refundApplyMapper;
    private final AuditTaskMapper auditTaskMapper;
    private final RefundRuleEngine ruleEngine;
    private final StringRedisTemplate redis;

    @Value("${app.refund.high-risk-amount:500}")
    private BigDecimal highRiskAmount;

    @Value("${app.refund.auto-approve-amount:200}")
    private BigDecimal autoApproveAmount;

    /**
     * 提交退款申请
     */
    @Transactional(rollbackFor = Exception.class)
    public SubmitResult submit(Long userId, String orderSn, String reason, String sessionId) {
        Order order = orderMapper.selectOne(new LambdaQueryWrapper<Order>()
                .eq(Order::getOrderSn, orderSn == null ? "" : orderSn.trim().toUpperCase())
                .eq(Order::getUserId, userId));
        if (order == null) {
            throw new BizException("未找到该订单");
        }

        // ---------- 幂等第一道：Redis SETNX ----------
        String idemKey = "refund:apply:" + order.getId() + ":" + userId;
        Boolean first = redis.opsForValue().setIfAbsent(idemKey, "1", Duration.ofMinutes(5));
        if (Boolean.FALSE.equals(first)) {
            throw new BizException("退款申请正在处理中，请勿重复提交");
        }

        try {
            // ---------- 规则校验 ----------
            RefundRuleEngine.CheckResult check = ruleEngine.check(order);
            if (!check.isPass()) {
                throw new BizException(check.getMessage());
            }

            // ---------- 风险分级 ----------
            Risk risk = evaluateRisk(order, userId);

            RefundApply apply = new RefundApply();
            apply.setOrderId(order.getId());
            apply.setUserId(userId);
            apply.setAmount(order.getTotalAmount());
            apply.setReason(reason);
            apply.setRiskLevel(risk.level);
            apply.setRiskReason(risk.reason);
            apply.setCreatedAt(LocalDateTime.now());

            boolean autoPass = risk.level.equals("LOW");
            apply.setStatus(autoPass ? "AUTO_APPROVED" : "PENDING_REVIEW");

            // ---------- 幂等第二道：唯一索引 (order_id, user_id) ----------
            try {
                refundApplyMapper.insert(apply);
            } catch (DuplicateKeyException e) {
                throw new BizException("该订单已提交过退款申请");
            }

            // ---------- 高风险：生成人工审核任务 ----------
            if (!autoPass) {
                AuditTask task = new AuditTask();
                task.setRefundId(apply.getId());
                task.setUserId(userId);
                task.setSessionId(sessionId);
                task.setRiskLevel(risk.level);
                task.setTriggerReason(risk.reason);
                task.setStatus("PENDING");
                task.setCreatedAt(LocalDateTime.now());
                auditTaskMapper.insert(task);
            }

            log.info("[Refund] 提交成功 refundId={} 金额={} 风险={}", apply.getId(), apply.getAmount(), risk.level);
            return new SubmitResult(apply.getId(), apply.getStatus(), risk.level, risk.reason, autoPass);
        } finally {
            // 成功或失败都要释放幂等键，否则 5 分钟内用户没法重试
            redis.delete(idemKey);
        }
    }

    /**
     * 风险分级：金额优先，其次看近 30 天退款频次
     */
    private Risk evaluateRisk(Order order, Long userId) {
        BigDecimal amount = order.getTotalAmount();

        if (amount.compareTo(highRiskAmount) >= 0) {
            return new Risk("HIGH", "高额退款申请：¥" + amount + "（≥ ¥" + highRiskAmount + "）");
        }
        if (amount.compareTo(autoApproveAmount) >= 0) {
            return new Risk("MEDIUM", "中额退款申请：¥" + amount + "（≥ ¥" + autoApproveAmount + "）");
        }

        LocalDateTime thirtyDaysAgo = LocalDateTime.now().minusDays(30);
        Long recent = refundApplyMapper.selectCount(new LambdaQueryWrapper<RefundApply>()
                .eq(RefundApply::getUserId, userId)
                .ge(RefundApply::getCreatedAt, thirtyDaysAgo));
        if (recent != null && recent >= 3) {
            return new Risk("HIGH", "近 30 天退款次数异常：" + recent + " 次");
        }
        return new Risk("LOW", "低风险，自动通过");
    }

    public record Risk(String level, String reason) {
    }

    public record SubmitResult(Long refundId, String status, String riskLevel, String riskReason, boolean autoPass) {
    }
}
