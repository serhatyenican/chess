-- The server decides who may change a game by the login (ADR 0020), so the player tokens of ADR 0015 are gone.
-- Dropping the column also drops its unique constraint, players_token_hash_unique.
alter table players
    drop column token_hash;
