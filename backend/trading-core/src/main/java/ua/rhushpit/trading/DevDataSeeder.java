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
import ua.rhushpit.trading.orders.CreateOrderRequest;
import ua.rhushpit.trading.orders.OrderService;
import ua.rhushpit.trading.orders.OrderType;
import ua.rhushpit.trading.shared.model.PlatformUser;
import ua.rhushpit.trading.shared.model.Side;
import ua.rhushpit.trading.shared.model.TimeInForce;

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
    private final OrderService orderService;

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

        seedOrders();

        log.info("Dev seed data initialized for users {} and {}", FIRST_USER_ID, SECOND_USER_ID);
    }

    /**
     * Orders of one symbol are matched in the order they are placed here. The comments show the result on an empty
     * database. Restarts are safe: placeOrder returns the existing order for a known clientOrderId.
     */
    private void seedOrders() {
        // AAPL: both FILLED
        seedOrder(SECOND_USER_ID, "seed:user2:1", "AAPL", Side.SELL, TimeInForce.GTC, 20, 250_00);
        seedOrder(FIRST_USER_ID, "seed:user1:1", "AAPL", Side.BUY, TimeInForce.GTC, 20, 250_00);

        // AAPL: user 2 FILLED, user 1 PARTIALLY_FILLED 8 / 30
        seedOrder(SECOND_USER_ID, "seed:user2:2", "AAPL", Side.SELL, TimeInForce.GTC, 8, 249_50);
        seedOrder(FIRST_USER_ID, "seed:user1:2", "AAPL", Side.BUY, TimeInForce.GTC, 30, 249_50);

        // MSFT: nobody sells yet, so the IOC order is CANCELLED
        seedOrder(FIRST_USER_ID, "seed:user1:3", "MSFT", Side.BUY, TimeInForce.IOC, 5, 480_00);

        // MSFT: $194,400.00 with fees is more than user 1 has, REJECTED
        seedOrder(FIRST_USER_ID, "seed:user1:4", "MSFT", Side.BUY, TimeInForce.GTC, 400, 485_00);

        // Prices do not cross, all stay OPEN
        seedOrder(FIRST_USER_ID, "seed:user1:5", "AAPL", Side.SELL, TimeInForce.GTC, 10, 258_00);
        seedOrder(FIRST_USER_ID, "seed:user1:6", "NVDA", Side.BUY, TimeInForce.GTC, 25, 181_20);
        seedOrder(SECOND_USER_ID, "seed:user2:3", "NVDA", Side.SELL, TimeInForce.GTC, 12, 184_50);
        seedOrder(SECOND_USER_ID, "seed:user2:4", "MSFT", Side.SELL, TimeInForce.GTC, 10, 490_00);
    }

    private void seedOrder(
            UUID userId,
            String clientOrderId,
            String symbol,
            Side side,
            TimeInForce timeInForce,
            long quantity,
            long limitPrice) {
        CreateOrderRequest request =
                new CreateOrderRequest(clientOrderId, symbol, side, OrderType.LIMIT, timeInForce, quantity, limitPrice);
        orderService.placeOrder(request, new PlatformUser(userId));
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
