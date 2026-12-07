package com.yuexuan.agent.tool;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yuexuan.agent.domain.Order;
import com.yuexuan.agent.domain.RefundApply;
import com.yuexuan.agent.mapper.OrderMapper;
import com.yuexuan.agent.mapper.RefundApplyMapper;
import com.yuexuan.agent.refund.RefundRuleEngine;
import com.yuexuan.agent.refund.RefundService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

/**
 * 退款类工具
 *
 * 注意：这些工具只是「入口」，真正的判断在 RefundRuleEngine 里。
 * 模型可以决定"调不调"，但决定不了"能不能退"。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RefundTools {

    private final OrderMapper orderMapper;
    private final RefundApplyMapper refundApplyMapper;
    private final RefundRuleEngine ruleEngine;
    private final RefundService refundService;

    @Tool(description = "检查某个订单是否符合退货条件，返回是否可以退以及原因")
    public String checkRefundEligibility(
            @ToolParam(description = "订单号，例如 SN20260501001") String orderSn,
            ToolContext ctx) {
        Long userId = userId(ctx);
        Order order = findOrder(userId, orderSn);
        if (order == null) {
            return "未找到该订单";
        }
        RefundRuleEngine.CheckResult r = ruleEngine.check(order);
        return (r.isPass() ? "可以退货：" : "不能退货：") + r.getMessage();
    }

    @Tool(description = "提交退货退款申请。调用前必须先确认用户是明确要退，且已经知道退款金额")
    public String submitRefund(
            @ToolParam(description = "订单号，例如 SN20260501001") String orderSn,
            @ToolParam(description = "用户填写的退款原因，例如 尺寸不合适 / 商品破损") String reason,
            ToolContext ctx) {
        Long userId = userId(ctx);
        String sessionId = String.valueOf(ctx.getContext().getOrDefault("sessionId", ""));
        try {
            RefundService.SubmitResult r = refundService.submit(userId, orderSn, reason, sessionId);
            if (r.autoPass()) {
                return "退货申请已自动审核通过。申请编号：" + r.refundId()
                        + "，预计 3-5 个工作日原路退回。";
            }
            return "已提交退货申请（申请编号 " + r.refundId() + "），"
                    + "因为「" + r.riskReason() + "」需要人工审核，我们会在 24 小时内联系您。";
        } catch (Exception e) {
            return "提交失败：" + e.getMessage();
        }
    }

    @Tool(description = "查询某个订单的退款申请当前进度")
    public String queryRefundStatus(
            @ToolParam(description = "订单号，例如 SN20260501001") String orderSn,
            ToolContext ctx) {
        Long userId = userId(ctx);
        Order order = findOrder(userId, orderSn);
        if (order == null) {
            return "未找到该订单";
        }
        RefundApply apply = refundApplyMapper.selectOne(new LambdaQueryWrapper<RefundApply>()
                .eq(RefundApply::getOrderId, order.getId())
                .eq(RefundApply::getUserId, userId)
                .orderByDesc(RefundApply::getCreatedAt)
                .last("limit 1"));
        if (apply == null) {
            return "该订单还没有退款申请记录";
        }
        return "退款申请状态：" + apply.getStatus()
                + "；金额：¥" + apply.getAmount()
                + "；风险等级：" + apply.getRiskLevel();
    }

    private Order findOrder(Long userId, String orderSn) {
        if (orderSn == null || orderSn.isBlank()) {
            return null;
        }
        return orderMapper.selectOne(new LambdaQueryWrapper<Order>()
                .eq(Order::getOrderSn, orderSn.trim().toUpperCase())
                .eq(Order::getUserId, userId));
    }

    private Long userId(ToolContext ctx) {
        Object v = ctx == null ? null : ctx.getContext().get("userId");
        if (v == null) {
            throw new IllegalStateException("工具上下文缺少 userId");
        }
        return Long.valueOf(String.valueOf(v));
    }
}
