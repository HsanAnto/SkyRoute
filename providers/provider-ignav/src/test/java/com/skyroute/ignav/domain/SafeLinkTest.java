package com.skyroute.ignav.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;

/** BR4.2: only a secure web address of a public host reaches the traveler. */
class SafeLinkTest {

    private static final String LINK = "https://www.example.com/book?flight=IB6586&x=%20a#top";

    @Test
    void aSecureAddressIsKeptAsItIs() {
        assertThat(SafeLink.check(LINK).link().value()).isEqualTo(LINK);
    }

    @ParameterizedTest
    @CsvSource({
        "www.example.com/book?a=1,      https://www.example.com/book?a=1",
        "//www.example.com/book,        https://www.example.com/book",
        "www.example.com:8443/book,     https://www.example.com:8443/book",
        "HTTPS://www.example.com/book,  https://www.example.com/book",
        "https://www.example.com./book, https://www.example.com./book"
    })
    void anAddressWithoutASchemeIsReadAsASecureOne(String address, String link) {
        assertThat(SafeLink.check(address).link().value()).isEqualTo(link);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "http://www.example.com/book            | NOT_HTTPS",
                "javascript://example.com/%0aalert(1)   | NOT_HTTPS",
                "ftp://www.example.com                  | NOT_HTTPS",
                "javascript:alert(1)                    | NOT_AN_ADDRESS",
                "data:text/html,hello                   | NOT_AN_ADDRESS",
                "https://www.example.com/a b            | NOT_AN_ADDRESS",
                "https://www.example.com\\@evil.example | NOT_AN_ADDRESS",
                "https://www.exámple.com/book           | NOT_AN_ADDRESS",
                "https:///book                          | NOT_AN_ADDRESS",
                "''                                     | NOT_AN_ADDRESS",
                "https://user:pass@www.example.com/book | CREDENTIALS",
                "mailto:someone@example.com             | CREDENTIALS",
                "https://localhost/book                 | HOST",
                "https://localhost./book                | HOST",
                "https://shop.localhost/book            | HOST",
                "https://printer.local/book             | HOST",
                "https://db.internal./book              | HOST",
                "https://intranet/book                  | HOST",
                "https://127.0.0.1/book                 | HOST",
                "https://10.1/book                      | HOST",
                "https://2130706433/book                | HOST",
                "https://0x7f.0x1/book                  | HOST",
                "https://[::1]/book                     | HOST"
            })
    void anUnsafeAddressIsRefusedWithItsReason(String address, SafeLink.Refusal reason) {
        SafeLink.Checked checked = SafeLink.check(address);

        assertThat(checked.link()).isNull();
        assertThat(checked.refusal()).isEqualTo(reason);
    }

    @ParameterizedTest
    @NullSource
    void aMissingAddressIsRefused(String address) {
        assertThat(SafeLink.check(address).refusal()).isEqualTo(SafeLink.Refusal.NOT_AN_ADDRESS);
    }

    @Test
    void anAddressHasAtMost2048CharactersWithItsScheme() {
        String host = "www.example.com/";

        assertThat(SafeLink.check(host + "a".repeat(2048 - 8 - host.length())).link())
                .isNotNull();
        assertThat(SafeLink.check(host + "a".repeat(2049 - 8 - host.length())).refusal())
                .isEqualTo(SafeLink.Refusal.TOO_LONG);
    }

    @Test
    void theAddressIsInNoTextForm() {
        assertThat(SafeLink.check(LINK).toString()).doesNotContain("example.com");
    }
}
