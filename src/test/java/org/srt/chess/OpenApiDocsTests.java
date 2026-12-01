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
                                "whitePlayer", "blackPlayer", "winner", "drawOfferedBy", "timeControl", "whiteTimeLeftMs", "blackTimeLeftMs",
                                "runningClock", "lastMove", "legalMoves", "yourColor", "playerToken"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"whitePlayer", "blackPlayer", "winner", "drawOfferedBy", "runningClock", "lastMove", "yourColor",
            "playerToken"})
    void marksTheFieldsOfTheGameThatCanBeNullAsNullable(String field) {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                .jsonPath("$.components.schemas.GameResponse.properties." + field + ".type")
                .value((List<String> types) -> assertThat(types).containsExactlyInAnyOrder("string", "null"));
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
    @ValueSource(strings = {"GameResponse", "StartGameRequest"})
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
    void makesTheBodyForStartingAGameOptional() {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                // A request body without "required" is optional in OpenAPI, so the generated type makes it optional.
                .jsonPath("$.paths['/api/games'].post.requestBody").exists()
                .jsonPath("$.paths['/api/games'].post.requestBody.required").doesNotExist()
                .jsonPath("$.components.schemas.StartGameRequest.required").doesNotExist();
    }

    @Test
    void documentsThePlayerTokenAsABearerScheme() {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                .jsonPath("$.components.securitySchemes.playerToken.type").isEqualTo("http")
                .jsonPath("$.components.securitySchemes.playerToken.scheme").isEqualTo("bearer")
                .jsonPath("$.paths['/api/games/{id}/moves'].post.security[0].playerToken").exists()
                .jsonPath("$.paths['/api/games/{id}'].patch.security[0].playerToken").exists()
                .jsonPath("$.paths['/api/games/{id}'].get.security[0].playerToken").exists()
                .jsonPath("$.paths['/api/games/{id}/moves'].post.responses['401'].headers['WWW-Authenticate']")
                .exists()
                .jsonPath("$.paths['/api/games/{id}/moves'].post.responses['403']").exists()
                .jsonPath("$.paths['/api/games/{id}'].patch.responses['401']").exists()
                // The header is the security scheme, not a parameter: OpenAPI ignores a parameter named Authorization.
                .jsonPath("$.paths['/api/games/{id}/moves'].post.parameters[?(@.name == 'Authorization')]").isEmpty();
    }

    @Test
    void allowsOnlyLeftResignedAndDrawAgreedWhenChangingTheStatus() {
        client.get().uri("/v3/api-docs")
                .exchange()
                .expectBody()
                .jsonPath("$.components.schemas.ChangeGameRequest.properties.status.enum")
                .value((List<String> values) -> assertThat(values).containsExactly("LEFT", "RESIGNED", "DRAW_AGREED"));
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
                // An operation that already answers 401 for a missing player token gets both reasons.
                .jsonPath("$.paths['/api/games/{id}/moves'].post.responses['401'].description")
                .isEqualTo("Not logged in, or a friend game, and no token of one of its players")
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
