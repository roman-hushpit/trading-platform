package ua.rhushpit.trading.instruments;

public record InstrumentView(String symbol, String isin, int quantityScale, String quoteCurrency, int priceScale) {}
