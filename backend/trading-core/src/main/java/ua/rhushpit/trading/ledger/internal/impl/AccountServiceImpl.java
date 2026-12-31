package ua.rhushpit.trading.ledger.internal.impl;

import static org.springframework.transaction.annotation.Propagation.MANDATORY;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.rhushpit.trading.ledger.AccountService;
import ua.rhushpit.trading.ledger.AssetBalanceSummary;
import ua.rhushpit.trading.ledger.exception.AccountNotFoundException;
import ua.rhushpit.trading.ledger.exception.UnsupportedAccountPurposeException;
import ua.rhushpit.trading.ledger.exception.UnsupportedAssetException;
import ua.rhushpit.trading.ledger.internal.data.repository.AccountRepository;
import ua.rhushpit.trading.ledger.internal.data.repository.AssetsRepository;
import ua.rhushpit.trading.ledger.model.AccountPurpose;
import ua.rhushpit.trading.shared.data.BaseEntity;

@Service
@RequiredArgsConstructor
public class AccountServiceImpl implements AccountService {

    // look V2__seed_reference_data.sql
    private static final UUID SYSTEM_OWNER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final AccountRepository accountRepository;
    private final AssetsRepository assetsRepository;

    @Transactional(propagation = MANDATORY)
    @Override
    public UUID getOrCreateUserAccount(UUID userId, String assetCode, AccountPurpose purpose) {
        if (!purpose.isUserOwned()) {
            throw new UnsupportedAccountPurposeException("Account purpose " + purpose + " is not supported for user");
        }
        return accountRepository
                .findByOwnerIdAndAssetCodeAndPurpose(userId, assetCode, purpose)
                .map(BaseEntity::getId)
                .orElseGet(() -> {
                    if (!assetsRepository.existsById(assetCode)) {
                        throw new UnsupportedAssetException("Asset with code " + assetCode + " is not supported");
                    }

                    accountRepository.insertIgnoreConflict(
                            UUID.randomUUID(),
                            userId,
                            purpose.name(),
                            assetCode,
                            purpose.getNormalBalance().name());
                    return accountRepository
                            .findByOwnerIdAndAssetCodeAndPurpose(userId, assetCode, purpose)
                            .map(BaseEntity::getId)
                            .orElseThrow();
                });
    }

    @Override
    public UUID getSystemAccount(String assetCode, AccountPurpose purpose) {
        if (purpose.isUserOwned()) {
            throw new UnsupportedAccountPurposeException("Account purpose " + purpose + " is not supported for system");
        }
        return accountRepository
                .findByOwnerIdAndAssetCodeAndPurpose(SYSTEM_OWNER_ID, assetCode, purpose)
                .map(BaseEntity::getId)
                .orElseThrow(() -> new AccountNotFoundException(
                        "System account not found for asset code " + assetCode + " and purpose " + purpose));
    }

    @Override
    public List<AssetBalanceSummary> getUserBalances(UUID userId) {
        return accountRepository.findUserBalanceSummaries(userId);
    }
}
