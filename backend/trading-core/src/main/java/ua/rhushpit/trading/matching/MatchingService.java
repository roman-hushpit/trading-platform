package ua.rhushpit.trading.matching;

public interface MatchingService {

    void enqueuePlace(PlaceOrderCommand placeOrderCommand);

    void enqueueCancel(CancelOrderCommand cancelOrderCommand);
}
