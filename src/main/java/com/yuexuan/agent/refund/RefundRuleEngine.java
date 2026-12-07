package com.yuexuan.agent.refund;

import com.yuexuan.agent.domain.Order;
import lombok.Builder;
import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 退货资格规则引擎
 *
 * 为什么是纯 Java 规则、不交给大模型：
 * 这是资损流程，规则必须是确定性的、可审计的、可单测的。
 * 大模型只负责把结果翻译成人话，不负责判断"能不能退"。
 */
@Component
public class RefundRuleEngine {

    @Value("${app.refund.deadline-days:7}")
    private int deadlineDays;

    /** 不可退类目 */
    private static final List<String> NON_REFUNDABLE = List.of("定制", "生鲜", "内衣", "贴身");

    /** 允许退货的订单状态 */
    private static final List<String> ALLOWED_STATUS = List.of("SHIPPED", "DELIVERED");

    public CheckResult check(Order order) {
        if (order == null) {
            return CheckResult.fail("未找到订单");
        }
        // 规则 1：订单状态
        if (!ALLOWED_STATUS.contains(order.getStatus())) {
            return CheckResult.fail("订单状态为 " + order.getStatus() + "，只有已发货或已签收的订单才能退");
        }
        // 规则 2：时效（从签收时间算，不是下单时间）
        LocalDateTime base = order.getDeliveredAt() != null ? order.getDeliveredAt() : order.getCreatedAt();
        if (base != null) {
            long days = Duration.between(base, LocalDateTime.now()).toDays();
            if (days > deadlineDays) {
                return CheckResult.fail("已超过 " + deadlineDays + " 天无理由退货期，当前已过 " + days + " 天");
            }
        }
        // 规则 3：类目
        String category = order.getCategory() == null ? "" : order.getCategory();
        for (String bad : NON_REFUNDABLE) {
            if (category.contains(bad)) {
                return CheckResult.fail("该类目（" + category + "）属于不支持无理由退货的商品");
            }
        }
        return CheckResult.ok("符合退货条件");
    }

    @Data
    @Builder
    public static class CheckResult {
        private boolean pass;
        private String message;

        public static CheckResult ok(String msg) {
            return CheckResult.builder().pass(true).message(msg).build();
        }

        public static CheckResult fail(String msg) {
            return CheckResult.builder().pass(false).message(msg).build();
        }
    }
}
