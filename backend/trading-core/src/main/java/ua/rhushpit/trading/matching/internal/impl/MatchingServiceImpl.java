package ua.rhushpit.trading.matching.internal.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import ua.rhushpit.trading.matching.CancelOrderCommand;
import ua.rhushpit.trading.matching.MatchingService;
import ua.rhushpit.trading.matching.PlaceOrderCommand;
import ua.rhushpit.trading.matching.internal.data.entity.MatchingCommandEntity;
import ua.rhushpit.trading.matching.internal.data.mapper.MatchingCommandMapper;
import ua.rhushpit.trading.matching.internal.data.repository.MatchingCommandRepository;
import ua.rhushpit.trading.matching.internal.event.MatchingCommandQueued;

@Service
@RequiredArgsConstructor
public class MatchingServiceImpl implements MatchingService {

    private final MatchingCommandRepository matchingCommandRepository;
    private final MatchingCommandMapper mapper;
    private final ApplicationEventPublisher applicationEventPublisher;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueuePlace(PlaceOrderCommand placeOrderCommand) {
        MatchingCommandEntity matchingCommand = mapper.toEntity(placeOrderCommand);
        matchingCommandRepository.save(matchingCommand);

        applicationEventPublisher.publishEvent(new MatchingCommandQueued(placeOrderCommand.symbol()));
    }

    @Override
    public void enqueueCancel(CancelOrderCommand cancelOrderCommand) {
        throw new UnsupportedOperationException("Cancel order command is not supported yet");
    }
}
