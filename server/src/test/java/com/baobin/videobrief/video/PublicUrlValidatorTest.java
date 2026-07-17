package com.baobin.videobrief.video;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PublicUrlValidatorTest {

    private final PublicUrlValidator validator = new PublicUrlValidator();

    @Test
    void rejectsNonHttpProtocols() {
        assertThatThrownBy(() -> validator.validate("file:///etc/passwd"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("HTTP");
    }

    @Test
    void rejectsLoopbackHosts() {
        assertThatThrownBy(() -> validator.validate("http://127.0.0.1/private.mp4"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Private-network");
    }
}
