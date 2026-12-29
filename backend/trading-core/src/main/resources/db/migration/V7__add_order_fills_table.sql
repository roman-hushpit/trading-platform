CREATE TABLE orders.order_fills
(
    id          UUID primary key,
    trade_id    UUID        NOT NULL,
    order_id    UUID        NOT NULL,
    quantity    BIGINT      NOT NULL,
    price       BIGINT      NOT NULL,
    fee         BIGINT      NOT NULL DEFAULT 0,
    executed_at TIMESTAMPTZ NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uk_order_fills_trade_id_order_id UNIQUE (trade_id, order_id),
    CONSTRAINT chk_order_fills_quantity CHECK (quantity > 0),
    CONSTRAINT chk_order_fills_price CHECK (price > 0),
    CONSTRAINT chk_order_fills_fee CHECK (fee >= 0)
);