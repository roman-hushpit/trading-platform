package ua.rhushpit.trading.shared.exception;

public class UnauthorizedAccessException extends DomainException {

    public UnauthorizedAccessException() {
        super(ErrorCode.UNAUTHORIZED_ACCESS, "Unauthorized");
    }
}
