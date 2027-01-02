package ua.rhushpit.trading.instruments.internal.api;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ua.rhushpit.trading.instruments.InstrumentService;
import ua.rhushpit.trading.instruments.InstrumentView;

@RestController
@RequestMapping("/api/instruments")
@RequiredArgsConstructor
public class InstrumentController {

    private final InstrumentService instrumentService;

    @GetMapping
    public List<InstrumentView> getInstruments() {
        return instrumentService.getTradableInstruments();
    }
}
