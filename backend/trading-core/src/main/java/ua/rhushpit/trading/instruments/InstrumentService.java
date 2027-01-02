package ua.rhushpit.trading.instruments;

import java.util.List;

public interface InstrumentService {
    List<InstrumentView> getTradableInstruments();
}
