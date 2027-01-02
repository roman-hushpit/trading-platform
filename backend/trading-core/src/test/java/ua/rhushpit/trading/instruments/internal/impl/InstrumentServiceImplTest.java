package ua.rhushpit.trading.instruments.internal.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ua.rhushpit.trading.instruments.InstrumentView;
import ua.rhushpit.trading.ledger.AssetDetails;
import ua.rhushpit.trading.ledger.AssetService;
import ua.rhushpit.trading.ledger.model.AssetKind;

@ExtendWith(MockitoExtension.class)
class InstrumentServiceImplTest {

    private static final AssetDetails USD = new AssetDetails("USD", null, AssetKind.CURRENCY, 2);
    private static final AssetDetails EUR = new AssetDetails("EUR", null, AssetKind.CURRENCY, 2);
    private static final AssetDetails AAPL = new AssetDetails("AAPL", "US0378331005", AssetKind.SECURITY, 0);
    private static final AssetDetails MSFT = new AssetDetails("MSFT", "US5949181045", AssetKind.SECURITY, 0);

    @Mock
    private AssetService assetService;

    @InjectMocks
    private InstrumentServiceImpl instrumentService;

    @Test
    void shouldReturnOnlySecuritiesSortedBySymbol() {
        when(assetService.getAllAssets()).thenReturn(List.of(MSFT, EUR, USD, AAPL));

        assertThat(instrumentService.getTradableInstruments())
                .containsExactly(
                        new InstrumentView("AAPL", "US0378331005", 0, "USD", 2),
                        new InstrumentView("MSFT", "US5949181045", 0, "USD", 2));
    }

    @Test
    void shouldFailWhenQuoteCurrencyIsMissing() {
        when(assetService.getAllAssets()).thenReturn(List.of(EUR, AAPL));

        assertThatThrownBy(() -> instrumentService.getTradableInstruments())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("USD");
    }
}
