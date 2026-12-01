-- Losing on time (ADR 0018): a new status, and the winner rule widened to it.

alter table games
    drop constraint games_status_known,
    add constraint games_status_known
        check (status in ('IN_PROGRESS', 'CHECKMATE', 'STALEMATE', 'LEFT', 'RESIGNED', 'DRAW_AGREED', 'TIMEOUT'));

alter table games
    drop constraint games_winner_when_won,
    add constraint games_winner_when_won
        check ((winner is not null) = (status in ('CHECKMATE', 'RESIGNED', 'TIMEOUT')));
