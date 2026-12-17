CREATE SCHEMA IF NOT EXISTS orders;

CREATE TABLE orders.orders
(
    id              UUID primary key,
    client_order_id VARCHAR(64) NOT NULL,
    user_id         UUID        NOT NULL,
    type            VARCHAR(25) NOT NULL,
    time_in_force   VARCHAR(25) NOT NULL,
    status          VARCHAR(50) NOT NULL,
    symbol          varchar(25) NOT NULL,
    side            VARCHAR(10) NOT NULL,
    limit_price     BIGINT      NOT NULL,
    filled_quantity BIGINT      NOT NULL DEFAULT 0,
    held_amount     BIGINT      NOT NULL DEFAULT 0,
    consumed_amount BIGINT      NOT NULL DEFAULT 0,
    quantity        BIGINT      NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uk_orders_client_order_id UNIQUE (user_id, client_order_id),
    CONSTRAINT chk_orders_side CHECK (side IN ('BUY', 'SELL')),
    CONSTRAINT chk_orders_type CHECK ( type IN ('LIMIT')),
    CONSTRAINT chk_orders_time_in_force CHECK (time_in_force in ('GTC', 'IOC')),
    CONSTRAINT chk_orders_status CHECK ( status in
                                         ('REJECTED', 'ACCEPTED', 'OPEN', 'PARTIALLY_FILLED', 'FILLED', 'CANCELLED')),
    CONSTRAINT chk_orders_quantity CHECK (quantity > 0),
    CONSTRAINT chk_orders_filled_quantity CHECK (filled_quantity >= 0 AND filled_quantity <= quantity),
    CONSTRAINT chk_orders_limit_price CHECK (limit_price > 0),
    CONSTRAINT chk_orders_held_amount CHECK ( held_amount >= 0 ),
    CONSTRAINT chk_orders_consumed_amount CHECK ( consumed_amount between 0 and held_amount)
);

