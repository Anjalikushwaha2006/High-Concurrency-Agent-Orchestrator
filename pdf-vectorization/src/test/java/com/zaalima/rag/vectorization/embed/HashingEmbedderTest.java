package com.zaalima.rag.vectorization.embed;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HashingEmbedderTest {

    private final HashingEmbedder embedder = new HashingEmbedder(128);

    private static double dot(float[] a, float[] b) {
        double sum = 0;
        for (int i = 0; i < a.length; i++) {
            sum += a[i] * b[i];
        }
        return sum;
    }

    @Test
    void hasTheRequestedSizeAndIsNormalised() {
        float[] v = embedder.embed("the quick brown fox");

        assertEquals(128, v.length);
        assertEquals(1.0, dot(v, v), 1e-5);
    }

    @Test
    void sameTextGivesSameVector() {
        assertArrayEquals(embedder.embed("Refund policy"), embedder.embed("refund   POLICY!"));
    }

    @Test
    void textsSharingWordsAreCloserThanUnrelatedTexts() {
        float[] question = embedder.embed("how do I get a refund");
        float[] related = embedder.embed("refund requests are paid back within ten days");
        float[] unrelated = embedder.embed("the office closes at five on fridays");

        assertTrue(dot(question, related) > dot(question, unrelated));
    }

    @Test
    void emptyTextGivesAZeroVector() {
        assertEquals(0.0, dot(embedder.embed(""), embedder.embed("")), 0.0);
    }
}
