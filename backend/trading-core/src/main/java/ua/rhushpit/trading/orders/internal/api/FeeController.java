package ua.rhushpit.trading.orders.internal.api;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ua.rhushpit.trading.orders.FeeDetails;
import ua.rhushpit.trading.orders.internal.impl.FeeService;

@RestController
@RequestMapping("/api/orders/fee")
@RequiredArgsConstructor
public class FeeController {

    private final FeeService feeService;

    @GetMapping
    public FeeDetails getTradingFee() {
        return new FeeDetails(feeService.getTradingFee());
    }
}
