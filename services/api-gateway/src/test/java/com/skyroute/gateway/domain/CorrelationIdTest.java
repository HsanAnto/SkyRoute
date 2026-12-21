package com.skyroute.gateway.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** BR2.2 and the correlation ID table in security-design.md. Written before {@link CorrelationId}. */
class CorrelationIdTest {

    private static final String LOWERCASE = "7f3c2a10-5b4e-4d2f-9a61-0c8e5d3b2e21";
    private static final String UPPERCASE = "7F3C2A10-5B4E-4D2F-9A61-0C8E5D3B2E21";
    private static final String LOWERCASE_UUID_PATTERN =
            "^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$";

    @Test
    void keepsAValidLowercaseUuid() {
        CorrelationId id = CorrelationId.fromHeader(LOWERCASE);

        assertThat(id.value()).isEqualTo(LOWERCASE);
        assertThat(id.wasReplaced()).isFalse();
    }

    @Test
    void normalizesAValidUppercaseUuidToLowercase() {
        CorrelationId id = CorrelationId.fromHeader(UPPERCASE);

        assertThat(id.value()).isEqualTo(LOWERCASE);
        assertThat(id.wasReplaced()).isFalse();
    }

    @ParameterizedTest
    @NullAndEmptySource
    void createsANewLowercaseUuidV4WhenAbsent(String header) {
        CorrelationId id = CorrelationId.fromHeader(header);

        assertThat(id.value()).matches(LOWERCASE_UUID_PATTERN);
        assertThat(UUID.fromString(id.value()).version()).isEqualTo(4);
        assertThat(id.wasReplaced()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "not-a-uuid",
                "7f3c2a10-5b4e-4d2f-9a61-0c8e5d3b2e2", // 35 characters
                "7f3c2a10-5b4e-4d2f-9a61-0c8e5d3b2e211", // 37 characters
                "7f3c2a10-5b4e-4d2f-9a61-0c8e5d3b2g21", // non-hex
                "7f3c2a1005b4e04d2f09a610c8e5d3b2e21x", // 36 characters, no dashes
                "7f3c2a10-5b4e-4d2f-9a61-0c8e5d3b\n2e2", // control character
                "7f3c2a10-5b4e-4d2f-9a61-0c8e5d3b2e21 " // trailing space, 37 characters
            })
    void replacesAMalformedValueWithANewUuid(String header) {
        CorrelationId id = CorrelationId.fromHeader(header);

        assertThat(id.value()).matches(LOWERCASE_UUID_PATTERN).isNotEqualTo(header);
        assertThat(id.wasReplaced()).isTrue();
    }

    @Test
    void replacesAnOversizedValueWithoutKeepingIt() {
        String oversized = LOWERCASE.repeat(1_000);

        CorrelationId id = CorrelationId.fromHeader(oversized);

        assertThat(id.value()).hasSize(36).matches(LOWERCASE_UUID_PATTERN);
        assertThat(id.wasReplaced()).isTrue();
    }

    @Test
    void createsADifferentIdEachTime() {
        assertThat(CorrelationId.fromHeader(null)).isNotEqualTo(CorrelationId.fromHeader(null));
    }

    @Test
    void neverExposesTheRejectedInputInToString() {
        String rejected = "evil\r\nInjected: header";

        CorrelationId id = CorrelationId.fromHeader(rejected);

        assertThat(id.toString())
                .doesNotContain("evil")
                .doesNotContain("Injected")
                .isEqualTo(id.value());
    }

    @Test
    void equalityIsByValue() {
        assertThat(CorrelationId.fromHeader(UPPERCASE)).isEqualTo(CorrelationId.fromHeader(LOWERCASE));
        assertThat(CorrelationId.fromHeader(LOWERCASE).hashCode())
                .isEqualTo(CorrelationId.fromHeader(UPPERCASE).hashCode());
    }

    @Test
    void newIdIsAlwaysAFreshLowercaseUuid() {
        CorrelationId id = CorrelationId.newId();

        assertThat(id.value()).matches(LOWERCASE_UUID_PATTERN);
        assertThat(id.wasReplaced()).isTrue();
    }

    @Test
    void rejectsNullFromInsideTheDomain() {
        assertThatThrownBy(() -> CorrelationId.ofValid(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CorrelationId.ofValid("not-a-uuid")).isInstanceOf(IllegalArgumentException.class);
    }
}
