package com.skyroute.ignav.contract;

import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Validates what we send to Ignav, and what the stand-in answers, against a trimmed copy of Ignav's own
 * specification, so that the stand-in cannot drift into a format Ignav does not have (NFR12.4).
 */
public final class IgnavSpecification {

    public static final String FARES = "FareSearchResponseModel";
    public static final String BOOKING_OPTIONS = "BookingOptionsResponseModel";
    public static final String ERROR = "ErrorResponseModel";

    private static final String FILE = "/ignav/ignav-openapi-trimmed.yaml";
    private static final String IRI = "https://ignav.skyroute.local/openapi";

    private static final SchemaRegistry REGISTRY = SchemaRegistry.withDefaultDialect(
            SpecificationVersion.DRAFT_2020_12,
            builder -> builder.schemas(iri -> iri.equals(IRI) ? specificationAsJson() : null));

    private IgnavSpecification() {}

    /**
     * @param schemaName name under {@code components/schemas} of the copy
     * @return the validation messages; empty when the document conforms
     */
    public static List<String> validate(String schemaName, String json) {
        return REGISTRY
                .getSchema(SchemaLocation.of(IRI + "#/components/schemas/" + schemaName))
                .validate(json, InputFormat.JSON)
                .stream()
                .map(Error::toString)
                .toList();
    }

    private static String specificationAsJson() {
        try (InputStream in = IgnavSpecification.class.getResourceAsStream(FILE)) {
            return new JsonMapper().writeValueAsString(new YAMLMapper().readTree(in));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
