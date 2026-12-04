/**
 * Game clocks (ADR 0018): the allowed time controls, and the clock state a timed game stores in its row.
 * <p>
 * This package knows nothing about games: {@code org.srt.chess.game} uses it, never the other way round. Ending a
 * game whose time has run out changes the game, so it lives there ({@code GameTimeouts}, {@code GameTimeoutJob}).
 */
package org.srt.chess.game.clock;
