-- Draw offers and agreed draws (ADR 0017). An open offer is part of the game's row, so offering, answering and
-- withdrawing it raise the game's version and are pushed like any other change.

alter table games
    drop constraint games_status_known,
    add constraint games_status_known
        check (status in ('IN_PROGRESS', 'CHECKMATE', 'STALEMATE', 'LEFT', 'RESIGNED', 'DRAW_AGREED'));

-- The color of the player who offered a draw the other hasn't answered yet. A game that has ended has no open offer.
alter table games
    add column draw_offered_by varchar,
    add constraint games_draw_offer_known check (draw_offered_by in ('WHITE', 'BLACK')),
    add constraint games_draw_offer_only_in_progress check (draw_offered_by is null or status = 'IN_PROGRESS');
