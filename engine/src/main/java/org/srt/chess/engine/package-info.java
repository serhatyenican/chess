/**
 * The chess engine: board, pieces, moves and the rules of chess, in pure Java.
 * <p>
 * The engine knows nothing about HTTP, Spring or the database, so its tests stay fast plain JUnit and the bot can
 * reuse it. It is a Gradle module of its own without Spring on its classpath, so the compiler enforces this
 * (ADR 0022).
 */
package org.srt.chess.engine;
