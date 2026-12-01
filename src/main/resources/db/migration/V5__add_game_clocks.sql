-- Game clocks (ADR 0018). The time control and each side's time left at the start of the current turn, plus when the
-- running clock started and when it reaches zero. All null for solo and untimed games.

alter table games
    add column initial_seconds    int,
    add column increment_seconds  int,
    add column white_time_left_ms bigint,
    add column black_time_left_ms bigint,
    add column turn_started_at    timestamptz,
    add column clock_deadline     timestamptz,
    -- A game has a time control and both times left, or none of them.
    add constraint games_clock_complete check (
        (initial_seconds is null) = (increment_seconds is null)
            and (initial_seconds is null) = (white_time_left_ms is null)
            and (initial_seconds is null) = (black_time_left_ms is null)),
    add constraint games_clock_not_negative check (
        initial_seconds > 0 and increment_seconds >= 0 and white_time_left_ms >= 0 and black_time_left_ms >= 0),
    add constraint games_clock_only_friend check (initial_seconds is null or mode = 'FRIEND'),
    -- A running clock has both its start and its deadline, and runs only in a timed game that is in progress.
    add constraint games_clock_running_complete check ((turn_started_at is null) = (clock_deadline is null)),
    add constraint games_clock_running_only_in_progress check (
        turn_started_at is null or (initial_seconds is not null and status = 'IN_PROGRESS'));

-- For the job that ends games on time: it looks for running clocks whose deadline has passed.
create index games_clock_deadline on games (clock_deadline) where clock_deadline is not null;
