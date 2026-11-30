-- Game modes and the players of a friend game (ADR 0015).

-- The default turns the games stored before this migration into solo games. It is dropped right after, so every
-- new game must say its mode.
alter table games
    add column mode varchar not null default 'SOLO',
    add constraint games_mode_known check (mode in ('SOLO', 'FRIEND'));
alter table games
    alter column mode drop default;

-- A player holds only the SHA-256 hash of their token, never the token itself.
create table players
(
    id         bigint generated always as identity primary key,
    game_id    uuid        not null references games (id),
    color      varchar     not null,
    token_hash varchar     not null,
    joined_at  timestamptz not null,
    constraint players_color_known check (color in ('WHITE', 'BLACK')),
    constraint players_one_per_color unique (game_id, color),
    constraint players_token_hash_unique unique (token_hash)
);
