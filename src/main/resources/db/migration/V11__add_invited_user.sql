-- A friend game can be meant for one user, the only one who may join it (ADR 0021). Null in a solo game, and in a
-- friend game that anyone with the link may join, until every friend game names its opponent (#237).
-- No index yet: the first query that looks games up by invited user is "my invites" (#225), which adds the one it
-- needs.
alter table games
    add column invited_user_id uuid references users;
