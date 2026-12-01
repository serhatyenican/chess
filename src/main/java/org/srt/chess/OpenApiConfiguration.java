package org.srt.chess;

import io.swagger.v3.oas.models.SpecVersion;
import io.swagger.v3.oas.models.media.Schema;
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
