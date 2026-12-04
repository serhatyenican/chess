/**
 * The game's REST API (ADR 0010): the controller, its request bodies, and the mapping of the game's errors to HTTP
 * answers as {@code ProblemDetail}s.
 * <p>
 * This package depends on {@code org.srt.chess.game}, never the other way round. The answers, such as
 * {@link org.srt.chess.game.GameResponse}, stay in {@code game}: {@link org.srt.chess.game.GameService} builds them
 * inside its transaction, and the same answer goes out over STOMP ({@code game.live}), not only over REST.
 * <p>
 * {@link org.srt.chess.game.api.GameExceptionHandler} answers only for the controllers in this package and below
 * ({@code basePackageClasses}).
 */
package org.srt.chess.game.api;
