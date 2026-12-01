package org.srt.chess;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.SpecVersion;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Adjustments to the OpenAPI spec that springdoc generates (ADR 0012).
 */
@Configuration(proxyBeanMethods = false)
class OpenApiConfiguration {

    /**
     * The operations that are open without login (ADR 0019), as "METHOD path". Must match {@code SecurityConfiguration}.
     */
    static final Set<String> OPEN_OPERATIONS = Set.of("POST /api/users", "POST /api/session", "GET /api/session");

    private static final String NOT_LOGGED_IN = "Not logged in";

    /**
     * Documents the 401 that every operation but the open ones can answer, because login is checked by Spring
     * Security before any controller, where springdoc can't see it.
     * <p>
     * Some operations already document a 401 for a missing player token (ADR 0015); their description is extended
     * instead, since an answer can only have one description per status.
     */
    @Bean
    OpenApiCustomizer notLoggedInResponses() {
        return openApi -> openApi.getPaths().forEach((path, item) -> item.readOperationsMap().forEach(
                (method, operation) -> {
                    if (!OPEN_OPERATIONS.contains(method + " " + path)) {
                        addNotLoggedIn(operation);
                    }
                }));
    }

    private static void addNotLoggedIn(Operation operation) {
        ApiResponses responses = operation.getResponses();
        ApiResponse existing = responses.get("401");
        if (existing != null) {
            String description = existing.getDescription();
            existing.setDescription(NOT_LOGGED_IN + ", or " + Character.toLowerCase(description.charAt(0))
                    + description.substring(1));
            return;
        }
        Schema<?> problemDetail = new Schema<>(SpecVersion.V31).$ref("#/components/schemas/ProblemDetail");
        responses.addApiResponse("401", new ApiResponse().description(NOT_LOGGED_IN).content(new Content()
                .addMediaType(org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                        new MediaType().schema(problemDetail))));
    }

    /**
     * Writes nullable references to other schemas the way OpenAPI 3.1 means them.
     * <p>
     * For a field such as {@code @Schema(nullable = true) TimeControl timeControl}, springdoc writes
     * {@code {"type": "null", "$ref": ".../TimeControl"}}. In OpenAPI 3.1 the keywords next to a {@code $ref} all
     * apply, so that says "null <em>and</em> a TimeControl", which no value is; the generated TypeScript type drops the
     * null. This rewrites such a field to {@code {"anyOf": [{"$ref": ".../TimeControl"}, {"type": "null"}]}}, which
     * the generator turns into {@code TimeControl | null}.
     */
    @Bean
    OpenApiCustomizer nullableReferences() {
        return openApi -> openApi.getComponents().getSchemas().values().stream()
                .map(Schema::getProperties)
                .filter(Objects::nonNull)
                .forEach(OpenApiConfiguration::rewriteNullableReferences);
    }

    @SuppressWarnings("rawtypes")
    private static void rewriteNullableReferences(Map<String, Schema> properties) {
        properties.replaceAll((name, property) -> isNullableReference(property) ? referenceOrNull(property) : property);
    }

    private static boolean isNullableReference(Schema<?> property) {
        return property.get$ref() != null && property.getTypes() != null && property.getTypes().contains("null");
    }

    private static Schema<?> referenceOrNull(Schema<?> property) {
        Schema<?> reference = new Schema<>(SpecVersion.V31).$ref(property.get$ref());
        Schema<?> nullType = new Schema<>(SpecVersion.V31);
        nullType.setTypes(Set.of("null"));
        Schema<?> result = new Schema<>(SpecVersion.V31);
        result.setDescription(property.getDescription());
        result.setAnyOf(List.of(reference, nullType));
        return result;
    }
}
