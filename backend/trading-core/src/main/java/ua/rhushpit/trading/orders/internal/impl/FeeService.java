package ua.rhushpit.trading.orders.internal.impl;

import org.springframework.stereotype.Component;

@Component
public class FeeService {
    public static final long FEE_PER_TRADE = 100L;

    public long getTradingFee() {
        return FEE_PER_TRADE;
    }
}
