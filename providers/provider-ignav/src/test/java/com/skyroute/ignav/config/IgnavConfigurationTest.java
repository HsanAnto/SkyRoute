package com.skyroute.ignav.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.skyroute.ignav.domain.CallMode;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.env.MockEnvironment;

/** The mode with real calls on, without a client that could use it. */
@ExtendWith(OutputCaptureExtension.class)
class IgnavConfigurationTest {

    @Test
    void realCallsAreAnnouncedAsAWarningWithoutTheKey(CapturedOutput output) {
        IgnavProperties properties = new IgnavProperties(
                "true",
                "http://localhost:1",
                "marker-key",
                false,
                Duration.ofMillis(3_700),
                Duration.ofMillis(3_200),
                Duration.ofSeconds(1));

        CallMode mode = new IgnavConfiguration().callMode(properties, new MockEnvironment());

        assertThat(mode).isInstanceOf(CallMode.Real.class);
        assertThat(output)
                .contains("WARN")
                .contains("Real Ignav calls are ON and use the allowance")
                .doesNotContain("marker-key", "stand-in");
    }
}
