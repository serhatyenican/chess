-- Every friend game is for one named opponent since #237 (ADR 0021). Friend games started before that without one,
-- and still waiting for their second player, can never be joined any more: they end as left, without a winner, like
-- a waiting game its creator leaves. Friend games that were joined keep their players and need no invited user.
update games
set status = 'LEFT'
where mode = 'FRIEND'
  and invited_user_id is null
  and status = 'IN_PROGRESS'
  and (select count(*) from players p where p.game_id = games.id) = 1;
