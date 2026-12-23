package ua.rhushpit.trading.matching.internal.event;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ua.rhushpit.trading.matching.internal.impl.MatchingEngine;

@ExtendWith(MockitoExtension.class)
class MatchingCommandListenerTest {

    @Mock
    private MatchingEngine matchingEngine;

    private MatchingCommandListener listener;

    @BeforeEach
    void setUp() {
        listener = new MatchingCommandListener(matchingEngine);
    }

    @Test
    void shouldForwardQueuedCommandToMatchingEngine() {
        MatchingCommandQueued command = new MatchingCommandQueued("AAPL");

        listener.on(command);

        verify(matchingEngine).matchSecurity(command);
        verifyNoMoreInteractions(matchingEngine);
    }

    @Test
    void shouldStartMatchingRecoveryWhenApplicationIsReady() {
        listener.onStartUp();

        verify(matchingEngine).matchAvailable();
        verifyNoMoreInteractions(matchingEngine);
    }
}
