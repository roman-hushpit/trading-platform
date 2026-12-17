CREATE SCHEMA IF NOT EXISTS matching;

CREATE TABLE matching.matching_commands
(
    sequence      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    symbol        VARCHAR(25) NOT NULL,
    type          VARCHAR(25) NOT NULL,
    order_id      UUID        NOT NULL,
    user_id       UUID        NOT NULL,
    time_in_force VARCHAR(25),
    side          VARCHAR(10),
    limit_price   BIGINT,
    quantity      BIGINT,
    processed_at  TIMESTAMPTZ,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),

    CONSTRAINT uk_matching_commands_order_type UNIQUE (order_id, type),
    CONSTRAINT chk_matching_command_type CHECK (type IN ('PLACE', 'CANCEL')),
    CONSTRAINT chk_matching_command_place_fields CHECK (
        (type = 'PLACE'
            AND time_in_force IN ('GTC', 'IOC')
            AND side IN ('BUY', 'SELL')
            AND limit_price > 0
            AND quantity > 0)
            OR
        (type = 'CANCEL'
            AND time_in_force IS NULL
            AND side IS NULL
            AND limit_price IS NULL
            AND quantity IS NULL)
        )
);

CREATE INDEX idx_matching_commands_pending
    ON matching.matching_commands (symbol, sequence)
    WHERE processed_at IS NULL;

CREATE SEQUENCE IF NOT EXISTS matching.seq_book_entries_book_sequence AS BIGINT;

CREATE TABLE matching.book_entries
(
    id                 UUID primary key,
    order_id           UUID        NOT NULL,
    user_id            UUID        NOT NULL,
    symbol             VARCHAR(25) NOT NULL,
    side               VARCHAR(10) NOT NULL,
    limit_price        BIGINT      NOT NULL,
    remaining_quantity BIGINT         NOT NULL,
    book_sequence      BIGINT         NOT NULL,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_book_entries_side CHECK (side IN ('BUY', 'SELL')),
    CONSTRAINT chk_book_entries_limit_price CHECK (limit_price > 0),
    CONSTRAINT chk_book_entries_remaining_quantity CHECK ( remaining_quantity > 0 ),
    CONSTRAINT uq_book_entries_book_sequence UNIQUE (book_sequence),
    CONSTRAINT uq_book_entries_order_id UNIQUE (order_id)
);

-- Книга продажів (Asks): найдешевші та найраніші першими
CREATE INDEX idx_book_entries_sell
    ON matching.book_entries (symbol, limit_price ASC, book_sequence ASC)
    WHERE side = 'SELL';

-- Книга покупок (Bids): найдорожчі та найраніші першими
CREATE INDEX idx_book_entries_buy
    ON matching.book_entries (symbol, limit_price DESC, book_sequence ASC)
    WHERE side = 'BUY';


CREATE TABLE matching.trades
(
    id             UUID PRIMARY KEY,
    symbol         VARCHAR(25) NOT NULL,
    taker_order_id UUID        NOT NULL,
    fill_no        BIGINT      NOT NULL,
    maker_order_id UUID        NOT NULL,
    taker_side     VARCHAR(10) NOT NULL ,
    buyer_user_id  UUID        NOT NULL,
    seller_user_id UUID        NOT NULL,
    price          BIGINT      NOT NULL,
    quantity       BIGINT         NOT NULL,
    fee            BIGINT      NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_trades_taker_side CHECK (taker_side IN ('BUY', 'SELL')),
    CONSTRAINT chk_trades_quantity CHECK ( quantity > 0 ),
    CONSTRAINT chk_trades_price CHECK ( price > 0 ),
    CONSTRAINT chk_trades_fee CHECK ( fee >= 0 ),
    CONSTRAINT chk_trades_orders_differ CHECK ( taker_order_id != maker_order_id ),
    CONSTRAINT uq_trades_order_fill UNIQUE (taker_order_id, fill_no)
);

CREATE INDEX idx_trades_maker_order_id ON matching.trades (maker_order_id);
