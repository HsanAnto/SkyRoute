package com.skyroute.ignav.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** BR1.1 to BR1.3 and BR1.5: one switch decides where calls go, and an unsafe combination has no mode at all. */
class CallModeTest {

    private static final String STAND_IN = "http://ignav-wiremock:8080";
    private static final String KEY = "test-ignav-key";

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"false", "TRUE", "True", " true", "true ", "yes", "on", "1", "\"true\""})
    void onlyTheExactTextTrueTurnsRealCallsOn(String realCalls) {
        IgnavTarget target = CallMode.resolve(realCalls, STAND_IN, KEY, false).target();

        assertThat(target.realCall()).isFalse();
        assertThat(target.address()).isEqualTo(URI.create(STAND_IN));
    }

    @Test
    void realModeUsesTheFixedAddressAndTheKey() {
        IgnavTarget target = CallMode.resolve("true", "http://somewhere-else.example", KEY, false)
                .target();

        assertThat(target.realCall()).isTrue();
        assertThat(target.address()).isEqualTo(URI.create("https://ignav.com"));
        assertThat(target.apiKey().value()).isEqualTo(KEY);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"https://ignav.com", "not an address"})
    void realModeDoesNotLookAtTheStandInAddress(String standInAddress) {
        assertThat(CallMode.resolve("true", standInAddress, KEY, false)).isInstanceOf(CallMode.Real.class);
    }

    @Test
    void standInModeDropsTheKey() {
        CallMode mode = CallMode.resolve("false", STAND_IN, KEY, false);

        assertThat(mode.target().apiKey()).isNull();
        assertThat(mode.toString()).doesNotContain(KEY);
        assertThat(mode.target().toString()).doesNotContain(KEY);
    }

    @Test
    void aMalformedKeyDoesNotStopTheStandIn() {
        assertThat(CallMode.resolve("false", STAND_IN, "two words", false)).isInstanceOf(CallMode.StandIn.class);
    }

    @Test
    void theTestProfileRefusesRealCallsAndAllowsTheStandIn() {
        assertThatThrownBy(() -> CallMode.resolve("true", STAND_IN, KEY, true))
                .isInstanceOf(InvalidSettingException.class)
                .hasMessageContaining("IGNAV_REAL_API")
                .hasMessageNotContaining(KEY);
        assertThat(CallMode.resolve("false", STAND_IN, null, true)).isInstanceOf(CallMode.StandIn.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void realCallsWithoutAKeyAreRefused(String key) {
        assertThatThrownBy(() -> CallMode.resolve("true", STAND_IN, key, false))
                .isInstanceOfSatisfying(
                        InvalidSettingException.class,
                        refused -> assertThat(refused.variable()).isEqualTo("IGNAV_API_KEY"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"marker key", "marker-key\n", " marker-key", "marker-ñ", "marker\u0000"})
    void aMalformedKeyIsRefusedWithoutShowingIt(String key) {
        assertThatThrownBy(() -> CallMode.resolve("true", STAND_IN, key, false))
                .isInstanceOf(InvalidSettingException.class)
                .hasMessageContaining("IGNAV_API_KEY")
                .hasMessageNotContaining("marker");
    }

    @Test
    void aKeyHasAtMost512Characters() {
        assertThat(CallMode.resolve("true", STAND_IN, "k".repeat(512), false)).isInstanceOf(CallMode.Real.class);
        assertThatThrownBy(() -> CallMode.resolve("true", STAND_IN, "k".repeat(513), false))
                .isInstanceOf(InvalidSettingException.class);
    }

    @Test
    void theKeyIsInNoTextForm() {
        CallMode mode = CallMode.resolve("true", STAND_IN, KEY, false);

        assertThat(mode.toString()).contains("[hidden]").doesNotContain(KEY);
        assertThat(mode.target().toString()).contains("[hidden]").doesNotContain(KEY);
        assertThat(mode.target().apiKey()).hasToString("[hidden]");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "ignav-wiremock:8080", "/path", "ftp://ignav-wiremock", "http://", "http://a b"})
    void aMissingOrUnusableStandInAddressIsRefused(String address) {
        assertThatThrownBy(() -> CallMode.resolve("false", address, null, false))
                .isInstanceOfSatisfying(
                        InvalidSettingException.class,
                        refused -> assertThat(refused.variable()).isEqualTo("IGNAV_BASE_URL"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://ignav.com",
                "http://ignav.com/",
                "https://IGNAV.com",
                "https://ignav.com.",
                "https://ignav.com:8443",
                "https://api.ignav.com",
                "https://a.b.Ignav.Com.:443/path",
                "https://someone@ignav.com"
            })
    void ignavCannotBeTheStandIn(String address) {
        assertThatThrownBy(() -> CallMode.resolve("false", address, null, false))
                .isInstanceOf(InvalidSettingException.class)
                .hasMessageContaining("IGNAV_BASE_URL");
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://ignav-wiremock:8080", "http://notignav.com", "http://ignav.com.example.org"})
    void anotherHostWithASimilarNameIsAllowed(String address) {
        assertThat(CallMode.resolve("false", address, null, false).target().address())
                .isEqualTo(URI.create(address));
    }
}
