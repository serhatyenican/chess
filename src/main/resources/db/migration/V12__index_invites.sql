-- "My invites" (#225) looks up the waiting games a user is invited to. Only games in progress can be waiting, so the
-- index leaves out every game that has ended and stays small.
create index games_invited_user_in_progress on games (invited_user_id) where status = 'IN_PROGRESS';
