package ua.rhushpit.trading.matching.internal.event;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Service;
import ua.rhushpit.trading.matching.internal.impl.MatchingEngine;

@Service
@RequiredArgsConstructor
public class MatchingCommandListener {

    private final MatchingEngine matchingEngine;

    @ApplicationModuleListener
    void on(MatchingCommandQueued command) {
        matchingEngine.matchSecurity(command);
    }

    @EventListener(ApplicationReadyEvent.class)
    void onStartUp() {
        matchingEngine.matchAvailable();
    }
}
