package ua.rhushpit.trading.orders;

public sealed interface CancellationResult
        permits CancellationResult.Accepted, CancellationResult.NotFound, CancellationResult.NotCancellable {
    record NotCancellable(OrderDetails order, CancellationResultReason reason) implements CancellationResult {}

    record NotFound() implements CancellationResult {}

    record Accepted(OrderDetails order) implements CancellationResult {}
}
