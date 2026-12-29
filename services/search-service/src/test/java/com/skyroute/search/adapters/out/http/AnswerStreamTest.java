package com.skyroute.search.adapters.out.http;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import org.junit.jupiter.api.Test;

class AnswerStreamTest {

    private final AnswerStream answer = new AnswerStream(new ByteArrayInputStream(new byte[] {1, 2}));

    @Test
    void isFinishedOnlyWhenTheEndWasReadByteByByte() throws IOException {
        assertThat(answer.read()).isEqualTo(1);
        assertThat(answer.read()).isEqualTo(2);
        assertThat(answer.finished()).isFalse();

        assertThat(answer.read()).isEqualTo(-1);
        assertThat(answer.finished()).isTrue();
    }

    @Test
    void isFinishedOnlyWhenTheEndWasReadInBlocks() throws IOException {
        byte[] buffer = new byte[8];
        assertThat(answer.read(buffer)).isEqualTo(2);
        assertThat(answer.finished()).isFalse();

        assertThat(answer.read(buffer)).isEqualTo(-1);
        assertThat(answer.finished()).isTrue();
    }

    @Test
    void isNotFinishedWhenItIsClosedEarly() throws IOException {
        answer.close();

        assertThat(answer.finished()).isFalse();
    }
}
