-- A player of a game is an account (ADR 0020).

-- The games stored so far belong to no account, and a player token can't say which account should get its seat, so
-- they are deleted rather than moved. Children first, because of the foreign keys.
delete from moves;
delete from players;
delete from games;

-- Every player is a user. The token hash stays for now, because the frontend still sends tokens; #205 drops it.
-- A null color is the owner of a solo game, who plays both sides.
alter table players
    add column user_id uuid not null references users (id),
    alter column token_hash drop not null,
    alter column color drop not null,
    add constraint players_one_seat_per_user unique (game_id, user_id);

-- At most one owner per solo game. A unique (game_id, color) can't do this: null colors never count as equal.
create unique index players_one_owner_per_game on players (game_id) where color is null;

-- For a user's games (v4 · M3). The unique (game_id, user_id) index starts with game_id, so it doesn't help here.
create index players_user_id on players (user_id);
