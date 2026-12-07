-- ============================================================
-- 本机直跑用：PostgreSQL 版建表脚本
-- 执行：psql -h localhost -U tang -d yuexuan_mall -f sql/schema-pg.sql
-- 说明：字段和 MySQL 版一一对应，只是类型写法不同
-- ============================================================

CREATE TABLE IF NOT EXISTS t_user (
    id          BIGSERIAL PRIMARY KEY,
    username    VARCHAR(64) NOT NULL,
    phone       VARCHAR(32),
    created_at  TIMESTAMP DEFAULT now()
);

CREATE TABLE IF NOT EXISTS t_order (
    id              BIGSERIAL PRIMARY KEY,
    order_sn        VARCHAR(64)   NOT NULL,
    user_id         BIGINT        NOT NULL,
    status          VARCHAR(32)   NOT NULL,
    total_amount    NUMERIC(12,2) NOT NULL,
    category        VARCHAR(32)   NOT NULL,
    items           TEXT,
    delivered_at    TIMESTAMP     NULL,
    created_at      TIMESTAMP DEFAULT now(),
    CONSTRAINT uk_order_sn UNIQUE (order_sn)
);
CREATE INDEX IF NOT EXISTS idx_order_user ON t_order(user_id);

CREATE TABLE IF NOT EXISTS t_refund_apply (
    id              BIGSERIAL PRIMARY KEY,
    order_id        BIGINT        NOT NULL,
    user_id         BIGINT        NOT NULL,
    amount          NUMERIC(12,2) NOT NULL,
    reason          VARCHAR(255),
    status          VARCHAR(32)   NOT NULL,
    risk_level      VARCHAR(16),
    risk_reason     VARCHAR(255),
    reviewed_by     VARCHAR(64),
    reviewed_at     TIMESTAMP,
    created_at      TIMESTAMP DEFAULT now(),
    CONSTRAINT uk_order_user UNIQUE (order_id, user_id)
);
CREATE INDEX IF NOT EXISTS idx_refund_status ON t_refund_apply(status);

CREATE TABLE IF NOT EXISTS t_audit_task (
    id              BIGSERIAL PRIMARY KEY,
    refund_id       BIGINT       NOT NULL,
    user_id         BIGINT       NOT NULL,
    session_id      VARCHAR(64),
    risk_level      VARCHAR(16)  NOT NULL,
    trigger_reason  VARCHAR(255),
    status          VARCHAR(32)  NOT NULL,
    remark          VARCHAR(255),
    created_at      TIMESTAMP DEFAULT now(),
    decided_at      TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_audit_status_time ON t_audit_task(status, created_at);

CREATE TABLE IF NOT EXISTS t_chat_session (
    id          BIGSERIAL PRIMARY KEY,
    session_id  VARCHAR(64) NOT NULL,
    user_id     BIGINT      NOT NULL,
    created_at  TIMESTAMP DEFAULT now(),
    CONSTRAINT uk_session UNIQUE (session_id)
);

-- 测试数据（重复执行不报错）
INSERT INTO t_user (id, username, phone) VALUES
    (1001, '张三', '13800000001'),
    (1002, '李四', '13800000002')
ON CONFLICT (id) DO NOTHING;

INSERT INTO t_order (order_sn, user_id, status, total_amount, category, items, delivered_at, created_at) VALUES
    ('SN20260501001', 1001, 'DELIVERED', 1580.00, '家具',
     '[{"name":"实木餐桌","qty":1,"price":1580}]',
     now() - interval '3 day', now() - interval '3 day'),
    ('SN20260501002', 1001, 'DELIVERED', 89.00, '五金',
     '[{"name":"门锁套装","qty":1,"price":89}]',
     now() - interval '2 day', now() - interval '2 day'),
    ('SN20260401003', 1002, 'DELIVERED', 2600.00, '家电',
     '[{"name":"嵌入式净水器","qty":1,"price":2600}]',
     now() - interval '1 day', now() - interval '1 day')
ON CONFLICT (order_sn) DO NOTHING;
