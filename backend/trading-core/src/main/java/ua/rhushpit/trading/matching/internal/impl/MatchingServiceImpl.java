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
import ua.rhushpit.trading.matching.internal.model.CommandType;
import ua.rhushpit.trading.shared.data.AdvisoryLockManager;
import ua.rhushpit.trading.shared.data.LockNamespace;

@Service
@RequiredArgsConstructor
public class MatchingServiceImpl implements MatchingService {

    private final MatchingCommandRepository matchingCommandRepository;
    private final MatchingCommandMapper mapper;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final AdvisoryLockManager advisoryLockManager;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueuePlace(PlaceOrderCommand placeOrderCommand) {
        MatchingCommandEntity matchingCommand = mapper.toEntity(placeOrderCommand);
        matchingCommandRepository.save(matchingCommand);

        applicationEventPublisher.publishEvent(new MatchingCommandQueued(placeOrderCommand.symbol()));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueueCancel(CancelOrderCommand cancelOrderCommand) {
        advisoryLockManager.acquireTransactionLock(
                LockNamespace.ORDER_CANCELLATION, cancelOrderCommand.orderId().hashCode());
        if (matchingCommandRepository.existsByOrderIdAndType(cancelOrderCommand.orderId(), CommandType.CANCEL)) {
            return;
        }
        MatchingCommandEntity matchingCommand = mapper.toEntity(cancelOrderCommand);
        matchingCommandRepository.save(matchingCommand);

        applicationEventPublisher.publishEvent(new MatchingCommandQueued(cancelOrderCommand.symbol()));
    }
}
