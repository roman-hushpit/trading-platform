CREATE TABLE ledger.transactions
(
    id         UUID primary key,
    reference  VARCHAR(100) NOT NULL,
    type       VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_transactions_type_values
        CHECK ( type IN ('DEPOSIT', 'ORDER_HOLD', 'TRADE', 'HOLD_RELEASE')),
    CONSTRAINT uq_transactions_reference UNIQUE (reference)
);

CREATE TABLE ledger.entries
(
    id             UUID PRIMARY KEY,
    transaction_id UUID        NOT NULL,
    account_id     UUID        NOT NULL,
    direction      VARCHAR(10) NOT NULL,
    amount         BIGINT      NOT NULL,
    type           VARCHAR(20) NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT chk_entries_amount CHECK ( amount > 0 ),
    CONSTRAINT fk_entries_transaction FOREIGN KEY (transaction_id)
        REFERENCES ledger.transactions (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_entries_account FOREIGN KEY (account_id)
        REFERENCES ledger.accounts (id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_entries_direction
        CHECK ( direction in ('DEBIT', 'CREDIT') ),
    CONSTRAINT chk_entries_type
        CHECK ( type in ('TRADE_PAYMENT', 'TRADE_PROCEEDS', 'FEE', 'SHARES_DELIVERY', 'HOLD',
                         'HOLD_RELEASE', 'DEPOSIT') )
);

CREATE INDEX idx_entries_account_id ON ledger.entries (account_id);
CREATE INDEX idx_entries_transaction_id ON ledger.entries (transaction_id);