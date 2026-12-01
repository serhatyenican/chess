-- User accounts (ADR 0019).

-- The username is stored as typed, because others see it that way. The unique index on its lower-case form makes
-- "Serhat" and "serhat" one account; lookups by name use lower(username) too, so they can use this index.
-- The password is stored only as a bcrypt hash, written by Spring's DelegatingPasswordEncoder ("{bcrypt}$2a$...").
create table users
(
    id            uuid primary key,
    username      varchar(20) not null,
    password_hash varchar     not null,
    created_at    timestamptz not null,
    constraint users_username_rules check (username ~ '^[A-Za-z0-9_]{3,20}$')
);

create unique index users_username_unique on users (lower(username));
