package ua.rhushpit.trading.matching.internal.data.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import ua.rhushpit.trading.matching.internal.data.entity.MatchingCommandEntity;

public interface MatchingCommandRepository extends JpaRepository<MatchingCommandEntity, Long> {}
