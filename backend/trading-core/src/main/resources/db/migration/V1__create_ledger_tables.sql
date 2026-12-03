CREATE SCHEMA IF NOT EXISTS ledger;

CREATE TABLE ledger.assets
(
    code  varchar(25) NOT NULL PRIMARY KEY,
    isin  varchar(12),
    kind  varchar(30) NOT NULL CHECK (kind IN ('CURRENCY', 'SECURITY')),
    scale INT         NOT NULL CHECK ( scale >= 0 ),
    CONSTRAINT chk_assets_isin_format
        CHECK (isin ~ '^[A-Z]{2}[A-Z0-9]{9}[0-9]$'
) ,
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
    purpose        varchar(20) NOT NULL CHECK ( purpose IN ('TREASURY', 'FEES', 'USER') ),
    asset_code     varchar(25) NOT NULL,
    normal_balance varchar(10) NOT NULL CHECK ( normal_balance IN ('DEBIT', 'CREDIT') ),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_accounts_assets
        FOREIGN KEY (asset_code)
            REFERENCES ledger.assets (code),
    CONSTRAINT uc_accounts_owner_id_purpose_asset_code
        UNIQUE (owner_id, purpose, asset_code)
);