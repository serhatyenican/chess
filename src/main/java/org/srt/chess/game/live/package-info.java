/**
 * Live updates over STOMP (ADR 0016): pushing every change of a game to its subscribers, tracking which players are
 * online, and letting only a game's players and its invited user subscribe.
 * <p>
 * This package depends on {@code org.srt.chess.game}, never the other way round: the game publishes
 * {@link org.srt.chess.game.GameChanged} without knowing who listens.
 */
package org.srt.chess.game.live;
