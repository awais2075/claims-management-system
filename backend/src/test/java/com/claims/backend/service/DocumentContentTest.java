package com.claims.backend.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** F6 (review 2026-12-11): an upload's first bytes must match its stated type. */
class DocumentContentTest {

    private static byte[] bytes(int... values) {
        var out = new byte[values.length];
        for (var i = 0; i < values.length; i++) {
            out[i] = (byte) values[i];
        }
        return out;
    }

    private static byte[] ascii(String s) {
        return s.getBytes(StandardCharsets.US_ASCII);
    }

    @Test
    void realFilesMatchTheirType() {
        assertThat(DocumentService.contentMatches(ascii("%PDF-1.7\n"), "application/pdf")).isTrue();
        assertThat(DocumentService.contentMatches(bytes(0xFF, 0xD8, 0xFF, 0xE0), "image/jpeg")).isTrue();
        assertThat(DocumentService.contentMatches(bytes(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A), "image/png")).isTrue();
        assertThat(DocumentService.contentMatches(ascii("RIFF\0\0\0\0WEBP"), "image/webp")).isTrue();
        assertThat(DocumentService.contentMatches(ascii("\0\0\0\u0018ftypheic"), "image/heic")).isTrue();
    }

    @Test
    void otherBytesDoNot() {
        assertThat(DocumentService.contentMatches(ascii("not really a picture"), "image/png")).isFalse();
        assertThat(DocumentService.contentMatches(bytes(0x89, 'P', 'N', 'G'), "application/pdf")).isFalse();
        assertThat(DocumentService.contentMatches(ascii("RIFF\0\0\0\0WAVE"), "image/webp")).isFalse();
        assertThat(DocumentService.contentMatches(ascii("\0\0\0\u0018ftypisom"), "image/heic")).isFalse();
        assertThat(DocumentService.contentMatches(ascii("%P"), "application/pdf")).isFalse();
        assertThat(DocumentService.contentMatches(new byte[0], "image/jpeg")).isFalse();
    }
}
