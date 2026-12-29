package ua.rhushpit.trading.orders.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import ua.rhushpit.trading.common.BaseIT;
import ua.rhushpit.trading.common.TradingTestSupport;
import ua.rhushpit.trading.ledger.model.AccountPurpose;
import ua.rhushpit.trading.orders.OrderStatus;
import ua.rhushpit.trading.shared.model.PlatformUser;

/**
 * End-to-end settlement: order placement, matching, order state and ledger postings (ADR 0003 §12).
 *
 * <p>Expected balances are literals worked out by hand. Do not derive them with the formulas from production code.
 */
class SettlementIT extends BaseIT {

    private static final String AAPL = "AAPL";

    @Autowired
    private TradingTestSupport trading;

    @Test
    void shouldSettleFullExecutionAtMakerPriceAndReleaseLeftoverHold() {
        // given: the maker asks less than the taker's limit, so the buyer gets price improvement
        PlatformUser seller = trading.userWithShares(AAPL, 10L);
        PlatformUser buyer = trading.userWithUsd(200_000L);

        // when
        UUID sellOrderId = trading.sellGtc(seller, AAPL, 10L, 14_900L);
        UUID buyOrderId = trading.buyGtc(buyer, AAPL, 10L, 15_000L);
        trading.awaitMatching(AAPL);

        // then
        // buyer
        long usdBalance = trading.balance(buyer, "USD", AccountPurpose.USER);
        long usdHoldBalance = trading.balance(buyer, "USD", AccountPurpose.HOLD);
        long aaplBalance = trading.balance(buyer, AAPL, AccountPurpose.USER);
        assertThat(usdBalance).isEqualTo(50_900);
        assertThat(usdHoldBalance).isEqualTo(0L);
        assertThat(aaplBalance).isEqualTo(10L);

        // seller: USD USER, AAPL USER / HOLD
        long sellerUsdBalance = trading.balance(seller, "USD", AccountPurpose.USER);
        long sellerAaplHoldBalance = trading.balance(seller, AAPL, AccountPurpose.HOLD);
        long sellerAaplBalance = trading.balance(seller, AAPL, AccountPurpose.USER);
        assertThat(sellerUsdBalance).isEqualTo(149_000L);
        assertThat(sellerAaplHoldBalance).isEqualTo(0L);
        assertThat(sellerAaplBalance).isEqualTo(0L);

        // fees
        long fees = trading.feesUsd();
        assertThat(fees).isEqualTo(100L);

        // both orders: status, filled quantity, consumed amount
        TradingTestSupport.OrderState buyOrderState = trading.order(buyOrderId);
        assertThat(buyOrderState.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(buyOrderState.filledQuantity()).isEqualTo(10L);
        assertThat(buyOrderState.consumedAmount()).isEqualTo(149_100L);

        TradingTestSupport.OrderState sellOrderState = trading.order(sellOrderId);
        assertThat(sellOrderState.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(sellOrderState.filledQuantity()).isEqualTo(10L);
        assertThat(sellOrderState.consumedAmount()).isEqualTo(10L);

        // fills of both orders: quantity, price, fee
        List<TradingTestSupport.Fill> buyOrderFills = trading.fills(buyOrderId);
        assertThat(buyOrderFills)
                .extracting(
                        TradingTestSupport.Fill::quantity, TradingTestSupport.Fill::price, TradingTestSupport.Fill::fee)
                .containsExactly(tuple(10L, 14_900L, 100L));

        List<TradingTestSupport.Fill> sellOrderFills = trading.fills(sellOrderId);
        assertThat(sellOrderFills)
                .extracting(
                        TradingTestSupport.Fill::quantity, TradingTestSupport.Fill::price, TradingTestSupport.Fill::fee)
                .containsExactly(tuple(10L, 14_900L, 0L));

        // hold release: who gets one and who does not
        long buyRelease = trading.postings(String.format("order:%s:release", buyOrderId));
        long sellRelease = trading.postings(String.format("order:%s:release", sellOrderId));

        assertThat(buyRelease).isEqualTo(1L);
        assertThat(sellRelease).isEqualTo(0L);

        assertEverythingReconciles();
    }

    @Test
    void shouldMoveOrderToOpenWhenNoMatchingHappened() {
        PlatformUser seller = trading.userWithShares(AAPL, 10L);

        // when
        UUID sellOrderId = trading.sellGtc(seller, AAPL, 10L, 14_900L);
        trading.awaitMatching(AAPL);

        // then
        long sellerUsdBalance = trading.balance(seller, "USD", AccountPurpose.USER);
        long sellerAaplHoldBalance = trading.balance(seller, AAPL, AccountPurpose.HOLD);
        long sellerAaplBalance = trading.balance(seller, AAPL, AccountPurpose.USER);
        assertThat(sellerUsdBalance).isEqualTo(0L);
        assertThat(sellerAaplHoldBalance).isEqualTo(10L);
        assertThat(sellerAaplBalance).isEqualTo(0L);

        // fees
        long fees = trading.feesUsd();
        assertThat(fees).isEqualTo(0L);

        TradingTestSupport.OrderState sellOrderState = trading.order(sellOrderId);
        assertThat(sellOrderState.status()).isEqualTo(OrderStatus.OPEN);
        assertThat(sellOrderState.filledQuantity()).isEqualTo(0L);
        assertThat(sellOrderState.consumedAmount()).isEqualTo(0L);

        assertEverythingReconciles();
    }

    @Test
    void shouldSettlePartialExecutionAtMakerPriceAndNotReleaseLeftoverHold() {
        PlatformUser seller = trading.userWithShares(AAPL, 5L);
        PlatformUser buyer = trading.userWithUsd(200_000L);

        // when
        UUID sellOrderId = trading.sellGtc(seller, AAPL, 5L, 15_000L);
        UUID buyOrderId = trading.buyGtc(buyer, AAPL, 10L, 15_000L);
        trading.awaitMatching(AAPL);

        // then
        // buyer
        long usdBalance = trading.balance(buyer, "USD", AccountPurpose.USER);
        long usdHoldBalance = trading.balance(buyer, "USD", AccountPurpose.HOLD);
        long aaplBalance = trading.balance(buyer, AAPL, AccountPurpose.USER);
        assertThat(usdBalance).isEqualTo(49_000L);
        assertThat(usdHoldBalance).isEqualTo(75_900L);
        assertThat(aaplBalance).isEqualTo(5L);

        // seller: USD USER, AAPL USER / HOLD
        long sellerUsdBalance = trading.balance(seller, "USD", AccountPurpose.USER);
        long sellerAaplHoldBalance = trading.balance(seller, AAPL, AccountPurpose.HOLD);
        long sellerAaplBalance = trading.balance(seller, AAPL, AccountPurpose.USER);
        assertThat(sellerUsdBalance).isEqualTo(75_000L);
        assertThat(sellerAaplHoldBalance).isEqualTo(0L);
        assertThat(sellerAaplBalance).isEqualTo(0L);

        // fees
        long fees = trading.feesUsd();
        assertThat(fees).isEqualTo(100L);

        // both orders: status, filled quantity, consumed amount
        TradingTestSupport.OrderState buyOrderState = trading.order(buyOrderId);
        assertThat(buyOrderState.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(buyOrderState.filledQuantity()).isEqualTo(5L);
        assertThat(buyOrderState.consumedAmount()).isEqualTo(75_100L);

        TradingTestSupport.OrderState sellOrderState = trading.order(sellOrderId);
        assertThat(sellOrderState.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(sellOrderState.filledQuantity()).isEqualTo(5L);
        assertThat(sellOrderState.consumedAmount()).isEqualTo(5L);

        // fills of both orders: quantity, price, fee
        List<TradingTestSupport.Fill> buyOrderFills = trading.fills(buyOrderId);
        assertThat(buyOrderFills)
                .extracting(
                        TradingTestSupport.Fill::quantity, TradingTestSupport.Fill::price, TradingTestSupport.Fill::fee)
                .containsExactly(tuple(5L, 15_000L, 100L));

        List<TradingTestSupport.Fill> sellOrderFills = trading.fills(sellOrderId);
        assertThat(sellOrderFills)
                .extracting(
                        TradingTestSupport.Fill::quantity, TradingTestSupport.Fill::price, TradingTestSupport.Fill::fee)
                .containsExactly(tuple(5L, 15_000L, 0L));

        // hold release: who gets one and who does not
        long buyRelease = trading.postings(String.format("order:%s:release", buyOrderId));
        long sellRelease = trading.postings(String.format("order:%s:release", sellOrderId));

        assertThat(buyRelease).isEqualTo(0L);
        assertThat(sellRelease).isEqualTo(0L);

        assertEverythingReconciles();
    }

    @Test
    void shouldSettleFullExecutionAtMakerPriceForFirstOrderAndNotReleaseHoldOfTheSecondOrder() {
        PlatformUser seller = trading.userWithShares(AAPL, 5L);
        PlatformUser buyer = trading.userWithUsd(400_000L);

        // when
        UUID sellOrderId = trading.sellGtc(seller, AAPL, 5L, 15_000L);
        UUID buyOrderId = trading.buyGtc(buyer, AAPL, 5L, 15_000L);
        UUID secondBuyOrderId = trading.buyGtc(buyer, AAPL, 10L, 15_000L);
        trading.awaitMatching(AAPL);

        // then
        // buyer
        long usdBalance = trading.balance(buyer, "USD", AccountPurpose.USER);
        long usdHoldBalance = trading.balance(buyer, "USD", AccountPurpose.HOLD);
        long aaplBalance = trading.balance(buyer, AAPL, AccountPurpose.USER);
        assertThat(usdBalance).isEqualTo(173_900L);
        assertThat(usdHoldBalance).isEqualTo(151_000L);
        assertThat(aaplBalance).isEqualTo(5L);

        // seller: USD USER, AAPL USER / HOLD
        long sellerUsdBalance = trading.balance(seller, "USD", AccountPurpose.USER);
        long sellerAaplHoldBalance = trading.balance(seller, AAPL, AccountPurpose.HOLD);
        long sellerAaplBalance = trading.balance(seller, AAPL, AccountPurpose.USER);
        assertThat(sellerUsdBalance).isEqualTo(75_000L);
        assertThat(sellerAaplHoldBalance).isEqualTo(0L);
        assertThat(sellerAaplBalance).isEqualTo(0L);

        // fees
        long fees = trading.feesUsd();
        assertThat(fees).isEqualTo(100L);

        // both orders: status, filled quantity, consumed amount
        TradingTestSupport.OrderState buyOrderState = trading.order(buyOrderId);
        assertThat(buyOrderState.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(buyOrderState.filledQuantity()).isEqualTo(5L);
        assertThat(buyOrderState.consumedAmount()).isEqualTo(75_100L);

        TradingTestSupport.OrderState secondBuyOrderState = trading.order(secondBuyOrderId);
        assertThat(secondBuyOrderState.status()).isEqualTo(OrderStatus.OPEN);
        assertThat(secondBuyOrderState.filledQuantity()).isEqualTo(0L);
        assertThat(secondBuyOrderState.consumedAmount()).isEqualTo(0L);

        TradingTestSupport.OrderState sellOrderState = trading.order(sellOrderId);
        assertThat(sellOrderState.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(sellOrderState.filledQuantity()).isEqualTo(5L);
        assertThat(sellOrderState.consumedAmount()).isEqualTo(5L);

        // fills of both orders: quantity, price, fee
        List<TradingTestSupport.Fill> buyOrderFills = trading.fills(buyOrderId);
        assertThat(buyOrderFills)
                .extracting(
                        TradingTestSupport.Fill::quantity, TradingTestSupport.Fill::price, TradingTestSupport.Fill::fee)
                .containsExactly(tuple(5L, 15_000L, 100L));

        List<TradingTestSupport.Fill> sellOrderFills = trading.fills(sellOrderId);
        assertThat(sellOrderFills)
                .extracting(
                        TradingTestSupport.Fill::quantity, TradingTestSupport.Fill::price, TradingTestSupport.Fill::fee)
                .containsExactly(tuple(5L, 15_000L, 0L));

        // hold release: who gets one and who does not
        long buyRelease = trading.postings(String.format("order:%s:release", buyOrderId));
        long secondBuyRelease = trading.postings(String.format("order:%s:release", secondBuyOrderId));
        long sellRelease = trading.postings(String.format("order:%s:release", sellOrderId));

        assertThat(buyRelease).isEqualTo(1L);
        assertThat(secondBuyRelease).isEqualTo(0L);
        assertThat(sellRelease).isEqualTo(0L);

        assertEverythingReconciles();
    }

    @Test
    void shouldSettlePartialExecutionAtMakerPriceAndReleaseLeftoverHoldForIOCBuyEvent() {
        PlatformUser seller = trading.userWithShares(AAPL, 10L);
        PlatformUser buyer = trading.userWithUsd(300_000L);

        // when
        UUID sellOrderId = trading.sellGtc(seller, AAPL, 10L, 14_900L);
        UUID buyOrderId = trading.buyIoc(buyer, AAPL, 15L, 15_000L);
        trading.awaitMatching(AAPL);

        // then
        // buyer
        long usdBalance = trading.balance(buyer, "USD", AccountPurpose.USER);
        long usdHoldBalance = trading.balance(buyer, "USD", AccountPurpose.HOLD);
        long aaplBalance = trading.balance(buyer, AAPL, AccountPurpose.USER);
        assertThat(usdBalance).isEqualTo(150_900L);
        assertThat(usdHoldBalance).isEqualTo(0L);
        assertThat(aaplBalance).isEqualTo(10L);

        // seller: USD USER, AAPL USER / HOLD
        long sellerUsdBalance = trading.balance(seller, "USD", AccountPurpose.USER);
        long sellerAaplHoldBalance = trading.balance(seller, AAPL, AccountPurpose.HOLD);
        long sellerAaplBalance = trading.balance(seller, AAPL, AccountPurpose.USER);
        assertThat(sellerUsdBalance).isEqualTo(149_000L);
        assertThat(sellerAaplHoldBalance).isEqualTo(0L);
        assertThat(sellerAaplBalance).isEqualTo(0L);

        // fees
        long fees = trading.feesUsd();
        assertThat(fees).isEqualTo(100L);

        // both orders: status, filled quantity, consumed amount
        TradingTestSupport.OrderState buyOrderState = trading.order(buyOrderId);
        assertThat(buyOrderState.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(buyOrderState.filledQuantity()).isEqualTo(10L);
        assertThat(buyOrderState.consumedAmount()).isEqualTo(149_100L);

        TradingTestSupport.OrderState sellOrderState = trading.order(sellOrderId);
        assertThat(sellOrderState.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(sellOrderState.filledQuantity()).isEqualTo(10L);
        assertThat(sellOrderState.consumedAmount()).isEqualTo(10L);

        // fills of both orders: quantity, price, fee
        List<TradingTestSupport.Fill> buyOrderFills = trading.fills(buyOrderId);
        assertThat(buyOrderFills)
                .extracting(
                        TradingTestSupport.Fill::quantity, TradingTestSupport.Fill::price, TradingTestSupport.Fill::fee)
                .containsExactly(tuple(10L, 14_900L, 100L));

        List<TradingTestSupport.Fill> sellOrderFills = trading.fills(sellOrderId);
        assertThat(sellOrderFills)
                .extracting(
                        TradingTestSupport.Fill::quantity, TradingTestSupport.Fill::price, TradingTestSupport.Fill::fee)
                .containsExactly(tuple(10L, 14_900L, 0L));

        // hold release: who gets one and who does not
        long buyRelease = trading.postings(String.format("order:%s:release", buyOrderId));
        long sellRelease = trading.postings(String.format("order:%s:release", sellOrderId));

        assertThat(buyRelease).isEqualTo(1L);
        assertThat(sellRelease).isEqualTo(0L);

        assertEverythingReconciles();
    }

    @Test
    void shouldSettlePartialExecutionAtMakerPriceAndReleaseLeftoverHoldForIOCSellEvent() {
        PlatformUser seller = trading.userWithShares(AAPL, 10L);
        PlatformUser buyer = trading.userWithUsd(300_000L);

        // when
        UUID buyOrderId = trading.buyGtc(buyer, AAPL, 5L, 15_000L);
        UUID sellOrderId = trading.sellIoc(seller, AAPL, 10L, 14_900L);
        trading.awaitMatching(AAPL);

        // then
        // buyer
        long usdBalance = trading.balance(buyer, "USD", AccountPurpose.USER);
        long usdHoldBalance = trading.balance(buyer, "USD", AccountPurpose.HOLD);
        long aaplBalance = trading.balance(buyer, AAPL, AccountPurpose.USER);
        assertThat(usdBalance).isEqualTo(224_900L);
        assertThat(usdHoldBalance).isEqualTo(0L);
        assertThat(aaplBalance).isEqualTo(5L);

        // seller: USD USER, AAPL USER / HOLD
        long sellerUsdBalance = trading.balance(seller, "USD", AccountPurpose.USER);
        long sellerAaplHoldBalance = trading.balance(seller, AAPL, AccountPurpose.HOLD);
        long sellerAaplBalance = trading.balance(seller, AAPL, AccountPurpose.USER);
        assertThat(sellerUsdBalance).isEqualTo(75_000L);
        assertThat(sellerAaplHoldBalance).isEqualTo(0L);
        assertThat(sellerAaplBalance).isEqualTo(5L);

        // fees
        long fees = trading.feesUsd();
        assertThat(fees).isEqualTo(100L);

        // both orders: status, filled quantity, consumed amount
        TradingTestSupport.OrderState buyOrderState = trading.order(buyOrderId);
        assertThat(buyOrderState.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(buyOrderState.filledQuantity()).isEqualTo(5L);
        assertThat(buyOrderState.consumedAmount()).isEqualTo(75_100L);

        TradingTestSupport.OrderState sellOrderState = trading.order(sellOrderId);
        assertThat(sellOrderState.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(sellOrderState.filledQuantity()).isEqualTo(5L);
        assertThat(sellOrderState.consumedAmount()).isEqualTo(5L);

        // fills of both orders: quantity, price, fee
        List<TradingTestSupport.Fill> buyOrderFills = trading.fills(buyOrderId);
        assertThat(buyOrderFills)
                .extracting(
                        TradingTestSupport.Fill::quantity, TradingTestSupport.Fill::price, TradingTestSupport.Fill::fee)
                .containsExactly(tuple(5L, 15000L, 100L));

        List<TradingTestSupport.Fill> sellOrderFills = trading.fills(sellOrderId);
        assertThat(sellOrderFills)
                .extracting(
                        TradingTestSupport.Fill::quantity, TradingTestSupport.Fill::price, TradingTestSupport.Fill::fee)
                .containsExactly(tuple(5L, 15000L, 0L));

        // hold release: who gets one and who does not
        long buyRelease = trading.postings(String.format("order:%s:release", buyOrderId));
        long sellRelease = trading.postings(String.format("order:%s:release", sellOrderId));

        assertThat(buyRelease).isEqualTo(1L);
        assertThat(sellRelease).isEqualTo(1L);

        assertEverythingReconciles();
    }

    @Test
    void shouldCancelIOCWhenNoMatchingFound() {
        PlatformUser seller = trading.userWithShares(AAPL, 10L);

        // when
        UUID sellOrderId = trading.sellIoc(seller, AAPL, 10L, 14_900L);
        trading.awaitMatching(AAPL);

        // then
        // seller: USD USER, AAPL USER / HOLD
        long sellerUsdBalance = trading.balance(seller, "USD", AccountPurpose.USER);
        long sellerAaplHoldBalance = trading.balance(seller, AAPL, AccountPurpose.HOLD);
        long sellerAaplBalance = trading.balance(seller, AAPL, AccountPurpose.USER);
        assertThat(sellerUsdBalance).isEqualTo(0L);
        assertThat(sellerAaplHoldBalance).isEqualTo(0L);
        assertThat(sellerAaplBalance).isEqualTo(10L);

        // fees
        long fees = trading.feesUsd();
        assertThat(fees).isEqualTo(0L);

        TradingTestSupport.OrderState sellOrderState = trading.order(sellOrderId);
        assertThat(sellOrderState.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(sellOrderState.filledQuantity()).isEqualTo(0L);
        assertThat(sellOrderState.consumedAmount()).isEqualTo(0L);

        List<TradingTestSupport.Fill> sellOrderFills = trading.fills(sellOrderId);
        assertThat(sellOrderFills).hasSize(0);

        // hold release: who gets one and who does not
        long sellRelease = trading.postings(String.format("order:%s:release", sellOrderId));

        assertThat(sellRelease).isEqualTo(1L);

        assertEverythingReconciles();
    }

    @Test
    void shouldChargeFeeToBuyerWhenBuyerIsMaker() {
        // given: the buyer rests in the book first, so the seller is the taker
        PlatformUser buyer = trading.userWithUsd(200_000L);
        PlatformUser seller = trading.userWithShares(AAPL, 10L);

        // when: the seller accepts less, but the trade executes at the maker's price
        UUID buyOrderId = trading.buyGtc(buyer, AAPL, 10L, 15_000L);
        UUID sellOrderId = trading.sellGtc(seller, AAPL, 10L, 14_900L);
        trading.awaitMatching(AAPL);

        // then: fills belong to the right orders, and the maker (buyer) pays the fee
        assertThat(trading.fills(buyOrderId))
                .extracting(
                        TradingTestSupport.Fill::quantity, TradingTestSupport.Fill::price, TradingTestSupport.Fill::fee)
                .containsExactly(tuple(10L, 15_000L, 100L));
        assertThat(trading.fills(sellOrderId))
                .extracting(
                        TradingTestSupport.Fill::quantity, TradingTestSupport.Fill::price, TradingTestSupport.Fill::fee)
                .containsExactly(tuple(10L, 15_000L, 0L));

        // buyer: held 151_000, consumed 150_100, released 900
        assertThat(trading.balance(buyer, "USD", AccountPurpose.USER)).isEqualTo(49_900L);
        assertThat(trading.balance(buyer, "USD", AccountPurpose.HOLD)).isZero();
        assertThat(trading.balance(buyer, AAPL, AccountPurpose.USER)).isEqualTo(10L);

        // seller: price improvement, no fee
        assertThat(trading.balance(seller, "USD", AccountPurpose.USER)).isEqualTo(150_000L);
        assertThat(trading.balance(seller, AAPL, AccountPurpose.HOLD)).isZero();

        assertThat(trading.feesUsd()).isEqualTo(100L);
        assertThat(trading.order(buyOrderId).status()).isEqualTo(OrderStatus.FILLED);
        assertThat(trading.order(sellOrderId).status()).isEqualTo(OrderStatus.FILLED);

        assertEverythingReconciles();
    }

    @Test
    void shouldChargeFeeForEachTradeAndReleaseHoldOnceWhenBuyIsFilledBySeveralTrades() {
        // given: three makers at different prices, all within the buyer's limit
        PlatformUser firstSeller = trading.userWithShares(AAPL, 4L);
        PlatformUser secondSeller = trading.userWithShares(AAPL, 3L);
        PlatformUser thirdSeller = trading.userWithShares(AAPL, 3L);
        PlatformUser buyer = trading.userWithUsd(200_000L);

        // when
        trading.sellGtc(firstSeller, AAPL, 4L, 14_800L);
        trading.sellGtc(secondSeller, AAPL, 3L, 14_900L);
        trading.sellGtc(thirdSeller, AAPL, 3L, 15_000L);
        UUID buyOrderId = trading.buyGtc(buyer, AAPL, 10L, 15_000L);
        trading.awaitMatching(AAPL);

        // then: one fee per trade
        assertThat(trading.fills(buyOrderId))
                .extracting(
                        TradingTestSupport.Fill::quantity, TradingTestSupport.Fill::price, TradingTestSupport.Fill::fee)
                .containsExactly(tuple(4L, 14_800L, 100L), tuple(3L, 14_900L, 100L), tuple(3L, 15_000L, 100L));
        assertThat(trading.feesUsd()).isEqualTo(300L);

        // payments 59_200 + 44_700 + 45_000 = 148_900, plus fees 300
        TradingTestSupport.OrderState buyOrderState = trading.order(buyOrderId);
        assertThat(buyOrderState.status()).isEqualTo(OrderStatus.FILLED);
        assertThat(buyOrderState.filledQuantity()).isEqualTo(10L);
        assertThat(buyOrderState.consumedAmount()).isEqualTo(149_200L);

        // buyer: held 151_000, consumed 149_200, released 1_800 in a single posting
        assertThat(trading.balance(buyer, "USD", AccountPurpose.USER)).isEqualTo(50_800L);
        assertThat(trading.balance(buyer, "USD", AccountPurpose.HOLD)).isZero();
        assertThat(trading.balance(buyer, AAPL, AccountPurpose.USER)).isEqualTo(10L);
        assertThat(trading.postings(String.format("order:%s:release", buyOrderId)))
                .isEqualTo(1L);

        // each seller is paid at their own price, without a fee
        assertThat(trading.balance(firstSeller, "USD", AccountPurpose.USER)).isEqualTo(59_200L);
        assertThat(trading.balance(secondSeller, "USD", AccountPurpose.USER)).isEqualTo(44_700L);
        assertThat(trading.balance(thirdSeller, "USD", AccountPurpose.USER)).isEqualTo(45_000L);

        assertEverythingReconciles();
    }

    @Test
    void shouldReconcileWhenOrdersRestOnBothSidesOfTheBook() {
        // given
        PlatformUser highAskSeller = trading.userWithShares(AAPL, 10L);
        PlatformUser seller = trading.userWithShares(AAPL, 5L);
        PlatformUser iocSeller = trading.userWithShares(AAPL, 1L);
        PlatformUser buyer = trading.userWithUsd(200_000L);

        // when: the buy order trades 5 as the taker, rests with 3, then trades 1 more as the maker
        UUID highAskOrderId = trading.sellGtc(highAskSeller, AAPL, 10L, 15_100L);
        trading.sellGtc(seller, AAPL, 5L, 15_000L);
        UUID buyOrderId = trading.buyGtc(buyer, AAPL, 8L, 15_000L);
        trading.sellIoc(iocSeller, AAPL, 1L, 14_900L);
        trading.awaitMatching(AAPL);

        // then: both sides of the book are populated, so every reconciliation query has data to check
        TradingTestSupport.OrderState buyOrderState = trading.order(buyOrderId);
        assertThat(buyOrderState.status()).isEqualTo(OrderStatus.PARTIALLY_FILLED);
        assertThat(buyOrderState.filledQuantity()).isEqualTo(6L);
        assertThat(buyOrderState.consumedAmount()).isEqualTo(90_200L);
        assertThat(trading.order(highAskOrderId).status()).isEqualTo(OrderStatus.OPEN);

        // buyer: held 120_800, consumed 90_200, nothing released while the order is live
        assertThat(trading.balance(buyer, "USD", AccountPurpose.USER)).isEqualTo(79_200L);
        assertThat(trading.balance(buyer, "USD", AccountPurpose.HOLD)).isEqualTo(30_600L);
        assertThat(trading.feesUsd()).isEqualTo(200L);

        assertEverythingReconciles();
    }

    private void assertEverythingReconciles() {
        assertLedgerReconciles();
        trading.assertTradingReconciles();
    }
}
