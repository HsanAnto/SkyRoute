package com.skyroute.search.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The public offer ID: opaque, safe in a web address, and strictly read (BR7.3, NFR9.8). */
class OfferIdTest {

    private static final String FINGERPRINT = new SearchKey(Provider.IGNAV, TestData.REQUEST).fingerprint();

    @ParameterizedTest
    @ValueSource(strings = {"ign-001", "a.b/c?d=e&f #%~", " padded "})
    void readsBackExactlyWhatWasWritten(String providerOfferId) {
        OfferId id = new OfferId(Provider.IGNAV, providerOfferId, FINGERPRINT);

        assertThat(id.text()).matches("^[A-Za-z0-9_-]+$");
        assertThat(OfferId.read(id.text())).contains(id);
    }

    @Test
    void theLongestIdFitsIn512Characters() {
        OfferId id = new OfferId(Provider.SKYROUTE_AIR, "_".repeat(256), FINGERPRINT);

        assertThat(id.text()).hasSizeLessThanOrEqualTo(OfferId.MAX_LENGTH);
        assertThat(OfferId.read(id.text())).contains(id);
    }

    @Test
    void theFingerprintIsAbsentForAProviderThatIsNeverStored() {
        OfferId id = new OfferId(Provider.SKYROUTE_AIR, "FL-7", null);

        assertThat(OfferId.read(id.text())).contains(id);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "stub_ign-001", "not base64!", "aGVsbG8", "../../etc/passwd"})
    void textThatIsNotAnOfferIdIsNotRead(String text) {
        assertThat(OfferId.read(text)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                // unknown provider; fingerprint too short, in uppercase, or with a key separator; no offer
                "KIWI.0000000000000000000000000000000000000000000000000000000000000000.x",
                "IGNAV.abc.x",
                "IGNAV.ABCDEF0000000000000000000000000000000000000000000000000000000000.x",
                "IGNAV.search:v1:000000000000000000000000000000000000000000000000000000.x",
                "IGNAV.0000000000000000000000000000000000000000000000000000000000000000."
            })
    void aWellEncodedIdWithAnInvalidPartIsNotRead(String content) {
        assertThat(OfferId.read(encode(content))).isEmpty();
    }

    @Test
    void textOver512CharactersIsNotRead() {
        String text = encode("IGNAV." + FINGERPRINT + "." + "x".repeat(400));

        assertThat(text).hasSizeGreaterThan(OfferId.MAX_LENGTH);
        assertThat(OfferId.read(text)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"a/b", "a.b", "..", "a b", "a%2Fb", "a?b", "vuelo:1"})
    void anIdOfSkyRouteAirWithAnythingButLettersDigitsHyphenAndUnderscoreIsNotRead(String providerOfferId) {
        assertThat(OfferId.read(encode("SKYROUTE_AIR.." + providerOfferId))).isEmpty();
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new OfferId(Provider.SKYROUTE_AIR, providerOfferId, null));
        assertThat(new OfferId(Provider.SERPAPI, providerOfferId, FINGERPRINT).providerOfferId())
                .isEqualTo(providerOfferId);
    }

    @Test
    void anIdOfSkyRouteAirHasAtMost256Characters() {
        String longest = "aZ09-_".repeat(43).substring(0, 256);

        assertThat(OfferId.read(new OfferId(Provider.SKYROUTE_AIR, longest, null).text()))
                .isPresent();
        assertThatIllegalArgumentException().isThrownBy(() -> new OfferId(Provider.SKYROUTE_AIR, longest + "a", null));
    }

    @Test
    void cannotBeBuiltWithAFingerprintOfAnotherForm() {
        assertThatIllegalArgumentException().isThrownBy(() -> new OfferId(Provider.IGNAV, "x", "abc"));
    }

    private static String encode(String content) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(content.getBytes(StandardCharsets.UTF_8));
    }
}
