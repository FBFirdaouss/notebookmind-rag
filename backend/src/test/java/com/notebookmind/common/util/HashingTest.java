package com.notebookmind.common.util;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class HashingTest {

    @Test
    void shouldComputeKnownSha256ForText() {
        assertThat(Hashing.sha256("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void shouldComputeSameDigestFromStream() throws Exception {
        byte[] payload = "contenu du document".getBytes(StandardCharsets.UTF_8);

        String fromBytes = Hashing.sha256(payload);
        String fromStream = Hashing.sha256(new ByteArrayInputStream(payload));

        assertThat(fromStream).isEqualTo(fromBytes);
    }

    @Test
    void shouldProduceDifferentDigestsForDifferentInputs() {
        assertThat(Hashing.sha256("document-a")).isNotEqualTo(Hashing.sha256("document-b"));
    }
}
