package com.zaalima.rag.vectorization.embed;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Uses the real local model (no network needed). The first test is slow because the model loads. */
class MiniLmEmbedderTest {

    private static MiniLmEmbedder embedder;

    @BeforeAll
    static void loadModel() {
        embedder = new MiniLmEmbedder();
    }

    private static double cosine(float[] a, float[] b) {
        double dot = 0;
        double na = 0;
        double nb = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        return dot / (Math.sqrt(na) * Math.sqrt(nb));
    }

    @Test
    void producesVectorsWith384Dimensions() {
        assertEquals(384, embedder.dimensions());
        assertEquals(384, embedder.embed("Hello vectors").length);
    }

    @Test
    void understandsMeaningNotJustWords() {
        float[] question = embedder.embed("How can I get my money back?");
        float[] related = embedder.embed("Customers may request a refund within 30 days of purchase.");
        float[] unrelated = embedder.embed("The cafeteria serves lunch from noon until two o'clock.");

        assertTrue(cosine(question, related) > cosine(question, unrelated),
                "a refund sentence must be closer to a money-back question than a cafeteria sentence");
    }
}
