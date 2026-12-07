-- ============================================================
-- 悦选商城 AI 客服 Agent —— 业务库建表脚本（MySQL 8）
-- 执行：docker compose 首次启动会自动执行；也可手动 source
-- ============================================================

-- 用户表
CREATE TABLE IF NOT EXISTS t_user (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    username    VARCHAR(64)  NOT NULL,
    phone       VARCHAR(32),
    created_at  DATETIME DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 订单表
CREATE TABLE IF NOT EXISTS t_order (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    order_sn        VARCHAR(64)   NOT NULL COMMENT '订单号',
    user_id         BIGINT        NOT NULL,
    status          VARCHAR(32)   NOT NULL COMMENT 'CREATED/PAID/SHIPPED/DELIVERED/CLOSED',
    total_amount    DECIMAL(12,2) NOT NULL COMMENT '订单金额',
    category        VARCHAR(32)   NOT NULL COMMENT '商品类目，用于判断是否可退',
    items           TEXT COMMENT '商品明细 JSON',
    delivered_at    DATETIME      NULL COMMENT '签收时间，退货时效以此为准',
    created_at      DATETIME      DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_order_sn (order_sn),
    KEY idx_user (user_id),
    KEY idx_user_status (user_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 退款申请表（幂等靠 order_id + user_id 唯一索引兜底）
CREATE TABLE IF NOT EXISTS t_refund_apply (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    order_id        BIGINT        NOT NULL,
    user_id         BIGINT        NOT NULL,
    amount          DECIMAL(12,2) NOT NULL,
    reason          VARCHAR(255),
    status          VARCHAR(32)   NOT NULL COMMENT 'SUBMITTED/AUTO_APPROVED/PENDING_REVIEW/APPROVED/REJECTED/REFUNDING/REFUNDED',
    risk_level      VARCHAR(16)   NULL COMMENT 'LOW/MEDIUM/HIGH',
    risk_reason     VARCHAR(255),
    reviewed_by     VARCHAR(64),
    reviewed_at     DATETIME,
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_order_user (order_id, user_id),
    KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 人工审核任务表
CREATE TABLE IF NOT EXISTS t_audit_task (
    id              BIGINT PRIMARY KEY AUTO_INCREMENT,
    refund_id       BIGINT       NOT NULL,
    user_id         BIGINT       NOT NULL,
    session_id      VARCHAR(64),
    risk_level      VARCHAR(16)  NOT NULL,
    trigger_reason  VARCHAR(255),
    status          VARCHAR(32)  NOT NULL COMMENT 'PENDING/APPROVED/REJECTED',
    remark          VARCHAR(255),
    created_at      DATETIME DEFAULT CURRENT_TIMESTAMP,
    decided_at      DATETIME,
    KEY idx_status_time (status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 会话表（校验 sessionId 是否属于当前登录用户，防串话）
CREATE TABLE IF NOT EXISTS t_chat_session (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    session_id  VARCHAR(64) NOT NULL,
    user_id     BIGINT      NOT NULL,
    created_at  DATETIME    DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_session (session_id),
    KEY idx_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ============================================================
-- 测试数据
-- ============================================================
INSERT INTO t_user (id, username, phone) VALUES
    (1001, '张三', '13800000001'),
    (1002, '李四', '13800000002')
ON DUPLICATE KEY UPDATE username = VALUES(username);

INSERT INTO t_order (order_sn, user_id, status, total_amount, category, items, delivered_at, created_at) VALUES
    ('SN20260501001', 1001, 'DELIVERED', 1580.00, '家具',
     '[{"name":"实木餐桌","qty":1,"price":1580}]',
     DATE_SUB(NOW(), INTERVAL 3 DAY), DATE_SUB(NOW(), INTERVAL 3 DAY)),
    ('SN20260501002', 1001, 'DELIVERED', 89.00, '五金',
     '[{"name":"门锁套装","qty":1,"price":89}]',
     DATE_SUB(NOW(), INTERVAL 2 DAY), DATE_SUB(NOW(), INTERVAL 2 DAY)),
    ('SN20260401003', 1002, 'DELIVERED', 2600.00, '家电',
     '[{"name":"嵌入式净水器","qty":1,"price":2600}]',
     DATE_SUB(NOW(), INTERVAL 1 DAY), DATE_SUB(NOW(), INTERVAL 1 DAY));
