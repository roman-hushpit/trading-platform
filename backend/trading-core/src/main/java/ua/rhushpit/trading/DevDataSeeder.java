package ua.rhushpit.trading;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import ua.rhushpit.trading.ledger.AccountService;
import ua.rhushpit.trading.ledger.PostTransactionCommand;
import ua.rhushpit.trading.ledger.PostTransactionService;
import ua.rhushpit.trading.ledger.model.AccountPurpose;
import ua.rhushpit.trading.ledger.model.Direction;
import ua.rhushpit.trading.ledger.model.EntryType;
import ua.rhushpit.trading.ledger.model.TransactionType;

@Slf4j
@Component
@Order(1)
@Profile("!test")
@RequiredArgsConstructor
public class DevDataSeeder implements ApplicationRunner {

    public static final UUID FIRST_USER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    public static final UUID SECOND_USER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");

    private final AccountService accountService;
    private final PostTransactionService postTransactionService;
    private final TransactionTemplate transactionTemplate;

    @Override
    public void run(ApplicationArguments args) {
        // User 1 (Buyer profile): $100,000.00 USD + 50 AAPL
        seedUserBalance(FIRST_USER_ID, "USD", 10_000_000L, "seed:user1:usd");
        seedUserBalance(FIRST_USER_ID, "AAPL", 50L, "seed:user1:aapl");

        // User 2 (Seller / Market Maker profile): $50,000.00 USD + 200 AAPL, 100 MSFT, 100 NVDA
        seedUserBalance(SECOND_USER_ID, "USD", 5_000_000L, "seed:user2:usd");
        seedUserBalance(SECOND_USER_ID, "AAPL", 200L, "seed:user2:aapl");
        seedUserBalance(SECOND_USER_ID, "MSFT", 100L, "seed:user2:msft");
        seedUserBalance(SECOND_USER_ID, "NVDA", 100L, "seed:user2:nvda");

        log.info("Dev seed data initialized for users {} and {}", FIRST_USER_ID, SECOND_USER_ID);
    }

    private void seedUserBalance(UUID userId, String assetCode, long amount, String reference) {
        UUID treasuryAccountId = accountService.getSystemAccount(assetCode, AccountPurpose.TREASURY);

        UUID userAccountId = transactionTemplate.execute(_ -> {
            accountService.getOrCreateUserAccount(userId, assetCode, AccountPurpose.HOLD);
            return accountService.getOrCreateUserAccount(userId, assetCode, AccountPurpose.USER);
        });

        PostTransactionCommand depositCommand = new PostTransactionCommand(
                reference,
                TransactionType.DEPOSIT,
                List.of(
                        new PostTransactionCommand.EntryLine(
                                treasuryAccountId, Direction.DEBIT, amount, EntryType.DEPOSIT),
                        new PostTransactionCommand.EntryLine(
                                userAccountId, Direction.CREDIT, amount, EntryType.DEPOSIT)));

        postTransactionService.post(depositCommand);
    }
}
