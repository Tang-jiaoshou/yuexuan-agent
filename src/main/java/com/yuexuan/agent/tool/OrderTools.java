package com.yuexuan.agent.tool;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yuexuan.agent.domain.Order;
import com.yuexuan.agent.mapper.OrderMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Service;

import java.time.format.DateTimeFormatter;

/**
 * 订单类工具（@Tool 交给模型调用）
 *
 * 安全要点：userId 从 ToolContext 里取，不从方法参数取。
 * 如果让 userId 变成模型可以填的参数，用户只要说"帮我查用户 1002 的订单"就能越权。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderTools {

    private final OrderMapper orderMapper;

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @Tool(description = "查询订单状态、金额、下单时间和签收时间。用户没给订单号时传空字符串，表示查该用户最近一单")
    public String queryOrder(@ToolParam(description = "订单号，例如 SN20260501001；没有就传空字符串") String orderSn,
                             ToolContext toolContext) {
        Long userId = currentUserId(toolContext);
        Order order;
        if (orderSn == null || orderSn.isBlank()) {
            order = orderMapper.selectOne(new LambdaQueryWrapper<Order>()
                    .eq(Order::getUserId, userId)
                    .orderByDesc(Order::getCreatedAt)
                    .last("limit 1"));
        } else {
            // 这里必须带 userId 条件，防止用户查别人的订单
            order = orderMapper.selectOne(new LambdaQueryWrapper<Order>()
                    .eq(Order::getOrderSn, orderSn.trim().toUpperCase())
                    .eq(Order::getUserId, userId));
        }

        if (order == null) {
            return "未查询到订单记录。如果用户刚下单，可能还没同步。";
        }
        return String.format(
                "订单号：%s；状态：%s；金额：¥%s；类目：%s；下单时间：%s；签收时间：%s",
                order.getOrderSn(),
                order.getStatus(),
                order.getTotalAmount(),
                order.getCategory(),
                order.getCreatedAt() == null ? "-" : order.getCreatedAt().format(FMT),
                order.getDeliveredAt() == null ? "未签收" : order.getDeliveredAt().format(FMT));
    }

    private Long currentUserId(ToolContext ctx) {
        Object v = ctx == null ? null : ctx.getContext().get("userId");
        if (v == null) {
            throw new IllegalStateException("工具上下文缺少 userId");
        }
        return Long.valueOf(String.valueOf(v));
    }
}
