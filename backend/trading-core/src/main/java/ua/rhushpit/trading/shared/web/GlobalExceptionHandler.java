package ua.rhushpit.trading.shared.web;

import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import ua.rhushpit.trading.shared.exception.DomainException;
import ua.rhushpit.trading.shared.exception.ErrorCode;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final String ERROR_TYPE_BASE = "https://rhushpit.ua/";

    @ExceptionHandler(DomainException.class)
    public ProblemDetail handleDomainException(DomainException ex) {
        HttpStatus status = resolveHttpStatus(ex.getErrorCode());

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, ex.getMessage());
        problem.setType(URI.create(ERROR_TYPE_BASE + ex.getErrorCode().name().toLowerCase()));
        problem.setTitle(status.getReasonPhrase());
        problem.setProperty("code", ex.getErrorCode().name());
        return problem;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidationException(MethodArgumentNotValidException ex) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Request validation failed");
        problem.setType(URI.create(ERROR_TYPE_BASE + "validation_failed"));
        problem.setTitle("Validation Failed");
        problem.setProperty("code", "VALIDATION_FAILED");
        problem.setProperty(
                "violations",
                ex.getBindingResult().getFieldErrors().stream()
                        .map(err -> err.getField() + ": " + err.getDefaultMessage())
                        .toList());
        return problem;
    }

    private HttpStatus resolveHttpStatus(ErrorCode code) {
        return switch (code) {
            case ORDER_NOT_FOUND, ACCOUNT_NOT_FOUND, ASSET_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case IDEMPOTENCY_CONFLICT, CONCURRENCY_CONFLICT, NON_CANCELABLE_ORDER -> HttpStatus.CONFLICT;
            case INVALID_ORDER, UNSUPPORTED_ASSET, UNSUPPORTED_ACCOUNT_PURPOSE, INSUFFICIENT_FUNDS ->
                HttpStatus.UNPROCESSABLE_CONTENT;
            case LEDGER_ERROR, SETTLEMENT_INVARIANT_VIOLATION -> HttpStatus.INTERNAL_SERVER_ERROR;
        };
    }
}
