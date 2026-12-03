-- Declining an invite (ADR 0021, #226): a new status. A declined game has no winner, so the winner rule stays as it is.

alter table games
    drop constraint games_status_known,
    add constraint games_status_known
        check (status in ('IN_PROGRESS', 'CHECKMATE', 'STALEMATE', 'LEFT', 'RESIGNED', 'DRAW_AGREED', 'TIMEOUT',
                          'DECLINED'));
