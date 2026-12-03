package ua.rhushpit.trading;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

class ModulithVerificationTests {

    ApplicationModules modules = ApplicationModules.of(TradingCoreApplication.class);

    @Test
    void verifiesModularStructure() {
        modules.verify();
    }
}
