package ua.rhushpit.trading.ledger.internal.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ua.rhushpit.trading.ledger.AssetDetails;
import ua.rhushpit.trading.ledger.exception.AssetNotFoundException;
import ua.rhushpit.trading.ledger.internal.data.entity.AssetEntity;
import ua.rhushpit.trading.ledger.internal.data.repository.AssetsRepository;
import ua.rhushpit.trading.ledger.model.AssetKind;

@ExtendWith(MockitoExtension.class)
class AssetServiceImplTest {

    private static final String AAPL = "AAPL";
    private static final String USD = "USD";

    @Mock
    private AssetsRepository assetsRepository;

    private AssetServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AssetServiceImpl(assetsRepository);
    }

    @Test
    void shouldTreatSecurityAsTradable() {
        when(assetsRepository.existsByCodeAndKind(AAPL, AssetKind.SECURITY)).thenReturn(true);

        assertThat(service.isTradableAsset(AAPL)).isTrue();
    }

    @Test
    void shouldNotTreatCurrencyAsTradable() {
        // USD exists, but only as CURRENCY, so the SECURITY lookup finds nothing
        when(assetsRepository.existsByCodeAndKind(USD, AssetKind.SECURITY)).thenReturn(false);

        assertThat(service.isTradableAsset(USD)).isFalse();
        verify(assetsRepository).existsByCodeAndKind(USD, AssetKind.SECURITY);
    }

    @Test
    void shouldNotTreatUnknownAssetAsTradable() {
        when(assetsRepository.existsByCodeAndKind("XYZ", AssetKind.SECURITY)).thenReturn(false);

        assertThat(service.isTradableAsset("XYZ")).isFalse();
    }

    @Test
    void shouldMapAssetDetails() {
        AssetEntity entity = asset(AAPL, "US0378331005", AssetKind.SECURITY, 0);
        when(assetsRepository.findById(AAPL)).thenReturn(Optional.of(entity));

        AssetDetails details = service.getAssetDetails(AAPL);

        assertThat(details).isEqualTo(new AssetDetails(AAPL, "US0378331005", AssetKind.SECURITY, 0));
    }

    @Test
    void shouldReturnAssetsOfEveryKind() {
        List<AssetEntity> entities =
                List.of(asset(USD, null, AssetKind.CURRENCY, 2), asset(AAPL, "US0378331005", AssetKind.SECURITY, 0));
        when(assetsRepository.findAll()).thenReturn(entities);

        assertThat(service.getAllAssets())
                .containsExactlyInAnyOrder(
                        new AssetDetails(USD, null, AssetKind.CURRENCY, 2),
                        new AssetDetails(AAPL, "US0378331005", AssetKind.SECURITY, 0));
    }

    @Test
    void shouldThrowWhenAssetDoesNotExist() {
        when(assetsRepository.findById("XYZ")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getAssetDetails("XYZ")).isInstanceOf(AssetNotFoundException.class);
    }

    private AssetEntity asset(String code, String isin, AssetKind kind, int scale) {
        AssetEntity entity = new AssetEntity();
        entity.setCode(code);
        entity.setIsin(isin);
        entity.setKind(kind);
        entity.setScale(scale);
        return entity;
    }
}
