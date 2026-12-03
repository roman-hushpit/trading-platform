package ua.rhushpit.trading;

import org.springframework.boot.SpringApplication;

public class TestTradingCoreApplication {

    public static void main(String[] args) {
        SpringApplication.from(TradingCoreApplication::main)
                .with(TestcontainersConfiguration.class)
                .run(args);
    }
}
