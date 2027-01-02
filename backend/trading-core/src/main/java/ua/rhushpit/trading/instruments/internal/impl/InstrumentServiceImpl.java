package ua.rhushpit.trading.instruments.internal.impl;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ua.rhushpit.trading.instruments.InstrumentService;
import ua.rhushpit.trading.instruments.InstrumentView;
import ua.rhushpit.trading.ledger.AssetDetails;
import ua.rhushpit.trading.ledger.AssetService;
import ua.rhushpit.trading.ledger.model.AssetKind;

@RequiredArgsConstructor
@Service
public class InstrumentServiceImpl implements InstrumentService {
    private static final String QUOTE_CURRENCY = "USD";
    private final AssetService assetService;

    @Override
    public List<InstrumentView> getTradableInstruments() {
        Map<String, AssetDetails> assetsByCode =
                assetService.getAllAssets().stream().collect(Collectors.toMap(AssetDetails::code, Function.identity()));

        AssetDetails quoteAsset = assetsByCode.get(QUOTE_CURRENCY);
        if (quoteAsset == null) {
            throw new IllegalStateException("Quote currency asset not found: " + QUOTE_CURRENCY);
        }

        return assetsByCode.values().stream()
                .filter(asset -> asset.kind() == AssetKind.SECURITY)
                .sorted(Comparator.comparing(AssetDetails::code))
                .map(security -> new InstrumentView(
                        security.code(), security.isin(), security.scale(), quoteAsset.code(), quoteAsset.scale()))
                .toList();
    }
}
