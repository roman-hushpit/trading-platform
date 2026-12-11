package ua.rhushpit.trading.ledger;

public interface PostTransactionService {

    PostingResult post(PostTransactionCommand command);
}
