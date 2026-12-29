package com.skyroute.search.adapters.out.http;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

/** Knows whether an answer was read to its end; if not, its connection is not free when the answer is closed. */
final class AnswerStream extends FilterInputStream {

    private boolean finished;

    AnswerStream(InputStream answer) {
        super(answer);
    }

    boolean finished() {
        return finished;
    }

    @Override
    public int read() throws IOException {
        int value = super.read();
        finished |= value < 0;
        return value;
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        int count = super.read(buffer, offset, length);
        finished |= count < 0;
        return count;
    }
}
