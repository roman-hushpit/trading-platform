package ua.rhushpit.trading.ledger.internal.impl;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import ua.rhushpit.trading.ledger.AssetBalanceSummary;
import ua.rhushpit.trading.ledger.exception.AccountNotFoundException;
import ua.rhushpit.trading.ledger.exception.UnsupportedAccountPurposeException;
import ua.rhushpit.trading.ledger.exception.UnsupportedAssetException;
import ua.rhushpit.trading.ledger.internal.data.entity.AccountEntity;
import ua.rhushpit.trading.ledger.internal.data.repository.AccountRepository;
import ua.rhushpit.trading.ledger.internal.data.repository.AssetsRepository;
import ua.rhushpit.trading.ledger.model.AccountPurpose;
import ua.rhushpit.trading.ledger.model.AssetKind;

@ExtendWith(MockitoExtension.class)
class AccountServiceImplTest {

    private static final UUID SYSTEM_OWNER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID USER_ID = UUID.fromString("20000000-0000-0000-0000-000000000001");

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private AssetsRepository assetsRepository;

    @InjectMocks
    private AccountServiceImpl service;

    @Test
    void shouldReturnExistingUserAccountIdWithoutCreating() {
        UUID existingAccountId = UUID.randomUUID();
        AccountEntity existing = accountEntity(existingAccountId);

        when(accountRepository.findByOwnerIdAndAssetCodeAndPurpose(USER_ID, "USD", AccountPurpose.USER))
                .thenReturn(Optional.of(existing));

        UUID result = service.getOrCreateUserAccount(USER_ID, "USD", AccountPurpose.USER);

        assertThat(result).isEqualTo(existingAccountId);
        verify(assetsRepository, never()).existsById(any());
        verify(accountRepository, never()).insertIgnoreConflict(any(), any(), any(), any(), any());
    }

    @Test
    void shouldCreateAndReturnNewUserAccountWhenMissing() {
        UUID createdAccountId = UUID.randomUUID();
        AccountEntity created = accountEntity(createdAccountId);

        when(accountRepository.findByOwnerIdAndAssetCodeAndPurpose(USER_ID, "AAPL", AccountPurpose.HOLD))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(created));
        when(assetsRepository.existsById("AAPL")).thenReturn(true);

        UUID result = service.getOrCreateUserAccount(USER_ID, "AAPL", AccountPurpose.HOLD);

        assertThat(result).isEqualTo(createdAccountId);
        verify(accountRepository)
                .insertIgnoreConflict(
                        any(UUID.class),
                        eq(USER_ID),
                        eq("HOLD"),
                        eq("AAPL"),
                        eq(AccountPurpose.HOLD.getNormalBalance().name()));
        verify(accountRepository, times(2)).findByOwnerIdAndAssetCodeAndPurpose(USER_ID, "AAPL", AccountPurpose.HOLD);
    }

    @Test
    void shouldThrowUnsupportedAccountPurposeWhenPurposeIsNotUserOwned() {
        assertThatThrownBy(() -> service.getOrCreateUserAccount(USER_ID, "USD", AccountPurpose.TREASURY))
                .isInstanceOf(UnsupportedAccountPurposeException.class);

        verify(accountRepository, never()).findByOwnerIdAndAssetCodeAndPurpose(any(), any(), any());
        verify(assetsRepository, never()).existsById(any());
        verify(accountRepository, never()).insertIgnoreConflict(any(), any(), any(), any(), any());
    }

    @Test
    void shouldThrowUnsupportedAssetWhenAssetDoesNotExist() {
        when(accountRepository.findByOwnerIdAndAssetCodeAndPurpose(USER_ID, "UNKNOWN", AccountPurpose.USER))
                .thenReturn(Optional.empty());
        when(assetsRepository.existsById("UNKNOWN")).thenReturn(false);

        assertThatThrownBy(() -> service.getOrCreateUserAccount(USER_ID, "UNKNOWN", AccountPurpose.USER))
                .isInstanceOf(UnsupportedAssetException.class);

        verify(accountRepository, never()).insertIgnoreConflict(any(), any(), any(), any(), any());
    }

    @Test
    void shouldReturnSystemAccountIdWhenFound() {
        UUID treasuryId = UUID.randomUUID();
        AccountEntity treasury = accountEntity(treasuryId);

        when(accountRepository.findByOwnerIdAndAssetCodeAndPurpose(SYSTEM_OWNER_ID, "USD", AccountPurpose.TREASURY))
                .thenReturn(Optional.of(treasury));

        UUID result = service.getSystemAccount("USD", AccountPurpose.TREASURY);

        assertThat(result).isEqualTo(treasuryId);
    }

    @Test
    void shouldThrowExceptionWhenNotSystemAccount() {
        assertThatThrownBy(() -> service.getSystemAccount("BTC", AccountPurpose.USER))
                .isInstanceOf(UnsupportedAccountPurposeException.class);
    }

    @Test
    void shouldThrowAccountNotFoundWhenSystemAccountIsMissing() {
        when(accountRepository.findByOwnerIdAndAssetCodeAndPurpose(SYSTEM_OWNER_ID, "BTC", AccountPurpose.FEES))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getSystemAccount("BTC", AccountPurpose.FEES))
                .isInstanceOf(AccountNotFoundException.class);
    }

    @Test
    void shouldReturnUserBalanceSummariesFromRepository() {
        List<AssetBalanceSummary> balances =
                List.of(new AssetBalanceSummary("USD", AssetKind.CURRENCY, 2, 1_000L, 250L, 1_250L));
        when(accountRepository.findUserBalanceSummaries(USER_ID)).thenReturn(balances);

        List<AssetBalanceSummary> result = service.getUserBalances(USER_ID);

        assertThat(result).isSameAs(balances);
        verify(accountRepository).findUserBalanceSummaries(USER_ID);
    }

    private static AccountEntity accountEntity(UUID id) {
        AccountEntity entity = new AccountEntity();
        ReflectionTestUtils.setField(entity, "id", id);
        return entity;
    }
}
