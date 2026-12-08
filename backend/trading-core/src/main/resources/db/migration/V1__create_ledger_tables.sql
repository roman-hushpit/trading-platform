CREATE SCHEMA IF NOT EXISTS ledger;

CREATE TABLE ledger.assets
(
    code  varchar(25) NOT NULL PRIMARY KEY,
    isin  varchar(12),
    kind  varchar(30) NOT NULL,
    scale INT         NOT NULL,
    CONSTRAINT chk_assets_scale
        CHECK (scale >= 0 ),
    CONSTRAINT chk_assets_kind_values
        CHECK (kind IN ('CURRENCY', 'SECURITY')),
    CONSTRAINT chk_assets_isin_format
        CHECK (isin ~ '^[A-Z]{2}[A-Z0-9]{9}[0-9]$'),
    CONSTRAINT chk_assets_isin_by_kind
        CHECK (
            (kind = 'CURRENCY' AND isin IS NULL) OR
            (kind = 'SECURITY' AND isin IS NOT NULL)
            )
);

CREATE TABLE ledger.accounts
(
    id             UUID PRIMARY KEY,
    owner_id       UUID        NOT NULL,
    purpose        varchar(20) NOT NULL,
    asset_code     varchar(25) NOT NULL,
    balance        BIGINT      NOT NULL DEFAULT 0,
    normal_balance varchar(10) NOT NULL,
    version        BIGINT      NOT NULL DEFAULT 0,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_accounts_purpose_values
        CHECK ( purpose IN ('TREASURY', 'FEES', 'USER', 'HOLD') ),
    CONSTRAINT chk_accounts_normal_balance_values
        CHECK ( normal_balance IN ('DEBIT', 'CREDIT') ),
    CONSTRAINT chk_accounts_positive_balance
        CHECK ( purpose NOT IN ('USER', 'HOLD') OR balance >= 0),
    CONSTRAINT fk_accounts_assets
        FOREIGN KEY (asset_code)
            REFERENCES ledger.assets (code),
    CONSTRAINT uc_accounts_owner_id_purpose_asset_code
        UNIQUE (owner_id, purpose, asset_code)
);