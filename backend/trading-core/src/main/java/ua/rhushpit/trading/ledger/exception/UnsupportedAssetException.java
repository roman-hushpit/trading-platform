package ua.rhushpit.trading.ledger.exception;

import ua.rhushpit.trading.shared.exception.ErrorCode;

public class UnsupportedAssetException extends LedgerException {
    public UnsupportedAssetException(String message) {
        super(ErrorCode.UNSUPPORTED_ASSET, message);
    }
}
