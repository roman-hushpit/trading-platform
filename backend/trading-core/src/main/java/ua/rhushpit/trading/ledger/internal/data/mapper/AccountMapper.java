package ua.rhushpit.trading.ledger.internal.data.mapper;

import org.springframework.stereotype.Component;
import ua.rhushpit.trading.ledger.internal.data.entity.AccountEntity;
import ua.rhushpit.trading.ledger.internal.domain.Account;

@Component
public class AccountMapper {
    public Account toDomain(AccountEntity accountEntity) {
        return Account.builder()
                .id(accountEntity.getId())
                .purpose(accountEntity.getPurpose())
                .assetCode(accountEntity.getAssetCode())
                .balance(accountEntity.getBalance())
                .normalBalance(accountEntity.getNormalBalance())
                .build();
    }
}
