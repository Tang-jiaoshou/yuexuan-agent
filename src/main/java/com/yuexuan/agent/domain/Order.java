package com.yuexuan.agent.domain;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 订单
 */
@Data
@TableName("t_order")
public class Order {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String orderSn;

    private Long userId;

    /** CREATED / PAID / SHIPPED / DELIVERED / CLOSED */
    private String status;

    private BigDecimal totalAmount;

    /** 商品类目，用于判断是否属于不可退类目 */
    private String category;

    /** 商品明细 JSON */
    private String items;

    /** 签收时间：退货时效从这天算，不是下单时间 */
    private LocalDateTime deliveredAt;

    private LocalDateTime createdAt;
}
