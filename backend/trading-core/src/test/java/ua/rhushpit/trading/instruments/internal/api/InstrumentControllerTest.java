package ua.rhushpit.trading.instruments.internal.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ua.rhushpit.trading.instruments.InstrumentService;
import ua.rhushpit.trading.instruments.InstrumentView;

@ExtendWith(MockitoExtension.class)
class InstrumentControllerTest {

    @Mock
    private InstrumentService instrumentService;

    @InjectMocks
    private InstrumentController controller;

    @Test
    void shouldReturnTradableInstruments() {
        List<InstrumentView> instruments = List.of(new InstrumentView("AAPL", "US0378331005", 0, "USD", 2));
        when(instrumentService.getTradableInstruments()).thenReturn(instruments);

        List<InstrumentView> result = controller.getInstruments();

        assertThat(result).isSameAs(instruments);
        verify(instrumentService).getTradableInstruments();
    }

    @Test
    void shouldReturnEmptyListWhenNoInstrumentsAreAvailable() {
        when(instrumentService.getTradableInstruments()).thenReturn(List.of());

        List<InstrumentView> result = controller.getInstruments();

        assertThat(result).isEmpty();
        verify(instrumentService).getTradableInstruments();
    }
}
