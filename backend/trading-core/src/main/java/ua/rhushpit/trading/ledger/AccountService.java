package ua.rhushpit.trading.ledger;

import java.util.List;
import java.util.UUID;
import ua.rhushpit.trading.ledger.model.AccountPurpose;

public interface AccountService {
    UUID getOrCreateUserAccount(UUID userId, String assetCode, AccountPurpose purpose);

    UUID getSystemAccount(String assetCode, AccountPurpose purpose);

    List<AssetBalanceSummary> getUserBalances(UUID userId);
}
