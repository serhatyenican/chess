/**
 * The game's errors: what {@link org.srt.chess.game.Game} and {@link org.srt.chess.game.GameService} throw when a
 * request breaks a rule, such as a move out of turn or joining a game meant for someone else. They know nothing about
 * HTTP; {@link org.srt.chess.game.api.GameExceptionHandler} turns them into problem details.
 * <p>
 * Grouped by kind rather than by topic like the other sub-packages: they are small value-like classes that depend on
 * almost nothing. Two take a {@link org.srt.chess.game.GameStatus}, so this package and {@code game} refer to each
 * other through that one enum.
 */
package org.srt.chess.game.exception;
