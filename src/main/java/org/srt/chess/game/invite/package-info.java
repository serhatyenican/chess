/**
 * Invites and recent opponents (ADR 0021): the friend games that wait for a user to join them, and the people they
 * played, read for the start page by {@link org.srt.chess.game.invite.InviteService}.
 * <p>
 * This package depends on {@code org.srt.chess.game}, never the other way round. It only reads games, with a
 * repository of its own; joining, declining and cancelling an invite change the game, so they stay in {@code game},
 * and so do the errors that guard starting and joining a friend game.
 */
package org.srt.chess.game.invite;
