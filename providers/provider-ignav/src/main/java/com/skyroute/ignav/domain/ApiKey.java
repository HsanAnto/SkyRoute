package com.skyroute.ignav.domain;

/** The key of the Ignav account. Its text form never shows it, so it cannot reach a log or an error by accident. */
public final class ApiKey {

    static final int MAX_LENGTH = 512;

    private static final String HIDDEN = "[hidden]";

    private final String value;

    private ApiKey(String value) {
        this.value = value;
    }

    /**
     * @throws InvalidSettingException when the text is missing, or is not a key that a header can carry; the message
     *     does not contain the text
     */
    public static ApiKey of(String text) {
        if (text == null || text.isBlank()) {
            throw new InvalidSettingException(
                    CallMode.API_KEY, "is missing, and real calls are on", "Set it, or set IGNAV_REAL_API=false.");
        }
        if (text.length() > MAX_LENGTH || !text.chars().allMatch(c -> c > ' ' && c <= '~')) {
            throw new InvalidSettingException(
                    CallMode.API_KEY,
                    "is not a valid key",
                    "Copy it again from the Ignav account: visible ASCII characters, no spaces, at most 512.");
        }
        return new ApiKey(text);
    }

    /** Only the code that sets the header of a call to Ignav may read it (ArchUnit). */
    public String value() {
        return value;
    }

    @Override
    public String toString() {
        return HIDDEN;
    }
}
