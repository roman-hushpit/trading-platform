package ua.rhushpit.trading.shared.impl;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ua.rhushpit.trading.shared.exception.UnauthorizedAccessException;
import ua.rhushpit.trading.shared.model.PlatformUser;
import ua.rhushpit.trading.shared.web.CurrentUserProvider;

@Service
@RequiredArgsConstructor
public class CurrentUserProviderImpl implements CurrentUserProvider {
    private static final UUID FIRST_USER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID SECOND_USER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");

    public static final String USER_ID_HEADER = "X-USER-ID";
    private final Set<UUID> registeredUsers = Set.of(FIRST_USER_ID, SECOND_USER_ID);
    private final HttpServletRequest request;

    @Override
    public PlatformUser getCurrentUser() {
        String headerValue = request.getHeader(USER_ID_HEADER);
        if (headerValue == null || headerValue.isBlank()) {
            throw new UnauthorizedAccessException();
        }
        try {
            var userId = UUID.fromString(headerValue.trim());
            if (!registeredUsers.contains(userId)) {
                throw new UnauthorizedAccessException();
            }
            return new PlatformUser(userId);
        } catch (IllegalArgumentException e) {
            throw new UnauthorizedAccessException();
        }
    }
}
