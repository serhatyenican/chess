package org.srt.chess;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.client.RestTestClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

/**
 * Reads the OpenAPI spec and Swagger UI over real HTTP (ADR 0012).
 * <p>
 * Besides "it's there", it checks the parts of the spec that are written by hand as annotations, because the
 * frontend's generated types depend on them: a mistake there would only show up as a wrong type in TypeScript.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class OpenApiDocsTests {

    @Autowired
    RestTestClient client;

    @Test
    void servesTheSpecWithTheGameEndpoints() {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.paths['/api/games'].post").exists()
                .jsonPath("$.paths['/api/games/{id}'].get").exists()
                .jsonPath("$.paths['/api/games/{id}'].patch").exists()
                .jsonPath("$.paths['/api/games/{id}/moves'].post").exists()
                .jsonPath("$.paths['/api/games/{id}/players'].post").exists();
    }

    @Test
    void documentsTheCreatedGameWithItsLocation() {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                .jsonPath("$.paths['/api/games'].post.responses['201'].headers.Location").exists()
                .jsonPath("$.paths['/api/games'].post.responses['200']").doesNotExist();
    }

    @Test
    void documentsErrorsAsProblemDetails() {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                .jsonPath("$.paths['/api/games/{id}/moves'].post.responses['422'].content['application/problem+json']"
                        + ".schema['$ref']").isEqualTo("#/components/schemas/ProblemDetail")
                .jsonPath("$.paths['/api/games/{id}/players'].post.responses['409'].content['application/problem+json']"
                        + ".schema['$ref']").isEqualTo("#/components/schemas/ProblemDetail")
                .jsonPath("$.paths['/api/games/{id}/moves/{ply}'].delete.responses['409']"
                        + ".content['application/problem+json'].schema['$ref']")
                .isEqualTo("#/components/schemas/ProblemDetail");
    }

    @Test
    void marksEveryFieldOfTheGameAsRequired() {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                .jsonPath("$.components.schemas.GameResponse.required").value((List<String> required) ->
                        assertThat(required).containsExactlyInAnyOrder(
                                "id", "version", "fen", "sideToMove", "check", "status", "mode", "waitingForOpponent",
                                "whitePlayer", "blackPlayer", "invitedUser", "winner", "drawOfferedBy", "timeControl",
                                "whiteTimeLeftMs", "blackTimeLeftMs", "runningClock", "lastMove", "moves",
                                "legalMoves", "yourColor", "youPlay"));
    }

    @Test
    void marksEveryFieldOfAPlayedMoveAsRequired() {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                .jsonPath("$.components.schemas.PlayedMove.required").value((List<String> required) ->
                        assertThat(required).containsExactlyInAnyOrder("ply", "uci", "san", "fen"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"whitePlayer", "blackPlayer", "invitedUser", "winner", "drawOfferedBy", "runningClock",
            "lastMove", "yourColor"})
    void marksTheFieldsOfTheGameThatCanBeNullAsNullable(String field) {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                .jsonPath("$.components.schemas.GameResponse.properties." + field + ".type")
                .value((List<String> types) -> assertThat(types).containsExactlyInAnyOrder("string", "null"));
    }

    @Test
    void marksEveryFieldOfTheGameListAsRequired() {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                .jsonPath("$.components.schemas.GameListResponse.required").value((List<String> required) ->
                        assertThat(required).containsExactlyInAnyOrder("games", "hasMore"))
                .jsonPath("$.components.schemas.GameSummary.required").value((List<String> required) ->
                        assertThat(required).containsExactlyInAnyOrder(
                                "id", "mode", "opponent", "invitedUser", "yourColor", "timeControl", "status",
                                "winner", "updatedAt"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"opponent", "invitedUser", "yourColor", "winner"})
    void marksTheFieldsOfTheGameSummaryThatCanBeNullAsNullable(String field) {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                .jsonPath("$.components.schemas.GameSummary.properties." + field + ".type")
                .value((List<String> types) -> assertThat(types).containsExactlyInAnyOrder("string", "null"));
    }

    @Test
    void documentsThePagesOfTheGameList() {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                .jsonPath("$.paths['/api/games'].get.parameters[*].name").value((List<String> names) ->
                        assertThat(names).containsExactly("page", "size"))
                .jsonPath("$.paths['/api/games'].get.responses['400'].content['application/problem+json']"
                        + ".schema['$ref']").isEqualTo("#/components/schemas/ProblemDetail");
    }

    @ParameterizedTest
    @ValueSource(strings = {"whiteTimeLeftMs", "blackTimeLeftMs"})
    void marksTheTimesLeftAsNullable(String field) {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                .jsonPath("$.components.schemas.GameResponse.properties." + field + ".type")
                .value((List<String> types) -> assertThat(types).containsExactlyInAnyOrder("integer", "null"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"GameResponse", "StartGameRequest", "GameSummary"})
    void writesTheNullableTimeControlAsAReferenceOrNull(String schema) {
        // springdoc alone would write {"type": "null", "$ref": ...}, which OpenAPI 3.1 reads as "both at once".
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                .jsonPath("$.components.schemas." + schema + ".properties.timeControl.$ref").doesNotExist()
                .jsonPath("$.components.schemas." + schema + ".properties.timeControl.anyOf[0].$ref")
                .isEqualTo("#/components/schemas/TimeControl")
                .jsonPath("$.components.schemas." + schema + ".properties.timeControl.anyOf[1].type")
                .isEqualTo("null");
    }

    @Test
    void requiresBothFieldsOfATimeControl() {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                .jsonPath("$.components.schemas.TimeControl.required").value((List<String> required) ->
                        assertThat(required).containsExactlyInAnyOrder("minutes", "incrementSeconds"));
    }

    @Test
    void makesTheBodyAndModeForStartingAGameRequired() {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                // Every start names its mode (#291), also a solo game.
                .jsonPath("$.paths['/api/games'].post.requestBody.required").isEqualTo(true)
                .jsonPath("$.components.schemas.StartGameRequest.required").value((List<String> required) ->
                        assertThat(required).containsExactly("mode"))
                .jsonPath("$.components.schemas.StartGameRequest.properties.mode.nullable").doesNotExist();
    }

    @Test
    void documentsChangesBySomeoneWhoIsNotAPlayerAsForbidden() {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                // The login decides who plays (ADR 0020): there are no player tokens any more.
                .jsonPath("$.components.securitySchemes").doesNotExist()
                .jsonPath("$.paths['/api/games/{id}/moves'].post.responses['403']").exists()
                .jsonPath("$.paths['/api/games/{id}'].patch.responses['403']").exists()
                .jsonPath("$.paths['/api/games/{id}/draw-offer'].post.responses['403']").exists()
                .jsonPath("$.paths['/api/games/{id}/draw-offer'].delete.responses['403']").exists()
                .jsonPath("$.paths['/api/games/{id}/moves/{ply}'].delete.responses['403']").exists();
    }

    @Test
    void allowsOnlyLeftResignedAndDrawAgreedWhenChangingTheStatus() {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                .jsonPath("$.components.schemas.ChangeGameRequest.properties.status.enum")
                .value((List<String> values) ->
                        assertThat(values).containsExactly("LEFT", "RESIGNED", "DRAW_AGREED", "DECLINED"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"400", "403", "409"})
    void documentsTheErrorsOfSigningUpAsProblemDetails(String status) {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                .jsonPath("$.paths['/api/users'].post.responses['201']").exists()
                .jsonPath("$.paths['/api/users'].post.responses['" + status + "'].content['application/problem+json']"
                        + ".schema['$ref']").isEqualTo("#/components/schemas/ProblemDetail");
    }

    @Test
    void requiresTheFieldsOfSigningUpAndOfAUser() {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                .jsonPath("$.components.schemas.SignUpRequest.required").value((List<String> required) ->
                        assertThat(required).containsExactlyInAnyOrder("username", "password"))
                .jsonPath("$.components.schemas.UserResponse.required").value((List<String> required) ->
                        assertThat(required).containsExactlyInAnyOrder("id", "username"))
                .jsonPath("$.components.schemas.UserResponse.properties.password").doesNotExist();
    }

    @Test
    void documentsLoggingInAndOut() {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                .jsonPath("$.paths['/api/session'].post.responses['401']").exists()
                .jsonPath("$.paths['/api/session'].get.responses['401']").exists()
                .jsonPath("$.paths['/api/session'].delete.responses['204']").exists()
                .jsonPath("$.components.schemas.LogInRequest.required").value((List<String> required) ->
                        assertThat(required).containsExactlyInAnyOrder("username", "password"));
    }

    @Test
    void documentsThatEveryGameEndpointNeedsLogin() {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                .jsonPath("$.paths['/api/games'].post.responses['401'].description").isEqualTo("Not logged in")
                .jsonPath("$.paths['/api/games'].post.responses['401'].content['application/problem+json']"
                        + ".schema['$ref']").isEqualTo("#/components/schemas/ProblemDetail")
                .jsonPath("$.paths['/api/games/{id}/moves'].post.responses['401'].description")
                .isEqualTo("Not logged in")
                // Signing up is open, so it never answers 401.
                .jsonPath("$.paths['/api/users'].post.responses['401']").doesNotExist();
    }

    @Test
    void servesSwaggerUi() {
        client.get().uri("/swagger-ui/index.html")
                .exchange()
                .expectStatus().isOk();
    }
}
