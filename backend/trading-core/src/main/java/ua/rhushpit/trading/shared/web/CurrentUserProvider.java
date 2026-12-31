package ua.rhushpit.trading.shared.web;

import ua.rhushpit.trading.shared.model.PlatformUser;

public interface CurrentUserProvider {
    PlatformUser getCurrentUser();
}
