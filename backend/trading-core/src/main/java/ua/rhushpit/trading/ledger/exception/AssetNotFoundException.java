package ua.rhushpit.trading.ledger.exception;

import ua.rhushpit.trading.shared.exception.ErrorCode;

public class AssetNotFoundException extends LedgerException {

    public AssetNotFoundException(String message) {
        super(ErrorCode.ASSET_NOT_FOUND, message);
    }
}
