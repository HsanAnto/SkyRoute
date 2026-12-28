package com.skyroute.search.adapters.out.http;

import com.skyroute.search.domain.RawOffer;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.exc.JacksonIOException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectReader;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the answers of a provider adapter without keeping them whole in memory. An answer to a search is read one offer
 * at a time and at most to its limit; the others are small (NFR9.4, NFR16.2).
 */
final class ProviderAnswerReader {

    static final int MAX_SEARCH_BYTES = 2 * 1024 * 1024;
    /** Enough for a link of 2048 characters, for one offer and for any Problem Details. */
    static final int MAX_SMALL_BYTES = 16 * 1024;

    private final JsonMapper json = JsonMapper.builder().build();
    /** For one offer; after it more follow in the same answer. */
    private final ObjectReader oneOffer = json.reader().without(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    /**
     * What an answer to a search says; a value that is missing or of the wrong type is {@code null}.
     *
     * @param offers as they came; an entry that is not an object is {@code null}
     */
    record SearchAnswer(String provider, Boolean realCall, List<RawOffer> offers) {}

    static final class TooLargeException extends IOException {
        private static final long serialVersionUID = 1L;

        private TooLargeException() {
            super("the answer is over the limit");
        }
    }

    /**
     * @throws TooLargeException as soon as more than {@link #MAX_SEARCH_BYTES} arrived
     * @throws JacksonException if it is not one JSON object
     * @throws IOException if the connection failed
     */
    SearchAnswer search(InputStream body) throws IOException {
        try (JsonParser parser = json.createParser(new Counted(body))) {
            String provider = null;
            Boolean realCall = null;
            List<RawOffer> offers = null;
            if (parser.nextToken() != JsonToken.START_OBJECT) {
                return new SearchAnswer(null, null, null);
            }
            while (parser.nextToken() == JsonToken.PROPERTY_NAME) {
                String name = parser.currentName();
                JsonToken value = parser.nextToken();
                switch (name) {
                    case "provider" -> provider = value == JsonToken.VALUE_STRING ? parser.getString() : null;
                    case "realCall" -> realCall = value.isBoolean() ? parser.getBooleanValue() : null;
                    case "offers" -> offers = value == JsonToken.START_ARRAY ? offers(parser) : null;
                    default -> {
                        // An unknown field: C2 may grow.
                    }
                }
                parser.skipChildren(); // does nothing after a value that was read
            }
            // Read to the end, so that the limit counts for the whole answer and nothing follows the object.
            return parser.nextToken() == null
                    ? new SearchAnswer(provider, realCall, offers)
                    : new SearchAnswer(null, null, null);
        } catch (JacksonIOException e) {
            throw e.getCause();
        }
    }

    private List<RawOffer> offers(JsonParser parser) {
        List<RawOffer> offers = new ArrayList<>();
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            if (parser.currentToken() == JsonToken.START_OBJECT) {
                offers.add(ProviderContract.offer(oneOffer.readTree(parser)));
            } else {
                parser.skipChildren();
                offers.add(null);
            }
        }
        return offers;
    }

    /** A body that is not JSON, or was cut because it is too large, reads as an answer without fields. */
    JsonNode small(InputStream body) throws IOException {
        byte[] bytes = body.readNBytes(MAX_SMALL_BYTES + 1);
        try {
            return bytes.length > MAX_SMALL_BYTES ? json.missingNode() : json.readTree(bytes);
        } catch (JacksonException e) {
            return json.missingNode();
        }
    }

    /** Ends the reading as soon as one byte too many has arrived. */
    private static final class Counted extends InputStream {

        private final InputStream body;
        private long count;

        private Counted(InputStream body) {
            this.body = body;
        }

        @Override
        public int read() throws IOException {
            int value = body.read();
            count(value < 0 ? 0 : 1);
            return value;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int read = body.read(buffer, offset, length);
            count(Math.max(read, 0));
            return read;
        }

        private void count(int read) throws TooLargeException {
            count += read;
            if (count > MAX_SEARCH_BYTES) {
                throw new TooLargeException();
            }
        }
    }
}
