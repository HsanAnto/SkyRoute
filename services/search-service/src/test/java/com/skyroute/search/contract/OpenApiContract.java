package com.skyroute.search.contract;

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Validates JSON documents against the schemas in {@code contracts/} (team Testing Posture:
 * the public API and the adapters are validated against the files in {@code contracts/}). OpenAPI 3.1 schemas are
 * JSON Schema 2020-12, so the spec is read as YAML, turned into JSON and registered under a local IRI; {@code $ref}s
 * inside it resolve against the same document.
 */
public final class OpenApiContract {

    private static final Path CONTRACTS = Path.of("..", "..", "contracts");
    private static final String BASE_IRI = "https://contracts.skyroute.local/";

    private static final SchemaRegistry REGISTRY = SchemaRegistry.withDefaultDialect(
            SpecificationVersion.DRAFT_2020_12, builder -> builder.schemas(OpenApiContract::loadAsJson));

    private OpenApiContract() {}

    /**
     * @param file file name under {@code contracts/openapi/}, for example {@code public-search.yaml}
     * @param schemaName name under {@code components/schemas}
     * @param json the document to check
     * @return the validation messages; empty when the document conforms
     */
    public static List<String> validate(String file, String schemaName, String json) {
        return validate(SchemaLocation.of(BASE_IRI + "openapi/" + file + "#/components/schemas/" + schemaName), json);
    }

    /**
     * @param file name of a JSON Schema file under {@code contracts/config/}
     * @param json the configuration file to check, as JSON
     */
    public static List<String> validateConfig(String file, String json) {
        return validate(SchemaLocation.of(BASE_IRI + "config/" + file), json);
    }

    private static List<String> validate(SchemaLocation location, String json) {
        Schema schema = REGISTRY.getSchema(location);
        return schema.validate(json, InputFormat.JSON).stream()
                .map(Error::toString)
                .toList();
    }

    private static String loadAsJson(String iri) {
        if (!iri.startsWith(BASE_IRI)) {
            return null;
        }
        Path spec = CONTRACTS
                .resolve(iri.substring(BASE_IRI.length()))
                .toAbsolutePath()
                .normalize();
        try {
            JsonNode tree = new YAMLMapper().readTree(Files.readString(spec));
            return new JsonMapper().writeValueAsString(tree);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Contract file not readable: " + spec, e);
        }
    }
}
