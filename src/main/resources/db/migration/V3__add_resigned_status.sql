-- Resigning a friend game (ADR 0017): a new status, and the winner rule widened from checkmate to checkmate and
-- resignation.

alter table games
    drop constraint games_status_known,
    add constraint games_status_known check (status in ('IN_PROGRESS', 'CHECKMATE', 'STALEMATE', 'LEFT', 'RESIGNED'));

alter table games
    drop constraint games_winner_only_on_checkmate,
    add constraint games_winner_when_won check ((winner is not null) = (status in ('CHECKMATE', 'RESIGNED')));
