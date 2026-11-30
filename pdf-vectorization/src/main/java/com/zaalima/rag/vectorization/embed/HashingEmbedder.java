package com.zaalima.rag.vectorization.embed;

import java.util.Locale;

/**
 * A tiny embedder with no model and no dependencies: every word is hashed into one of N slots.
 * Texts that share words get similar vectors. It is NOT a real semantic model (it does not know that
 * "car" and "automobile" mean the same), so it is meant for unit tests and quick offline demos.
 * Use {@link MiniLmEmbedder} for real work.
 */
public final class HashingEmbedder implements Embedder {

    private final int dimensions;

    public HashingEmbedder(int dimensions) {
        if (dimensions < 8) {
            throw new IllegalArgumentException("dimensions must be at least 8");
        }
        this.dimensions = dimensions;
    }

    @Override
    public int dimensions() {
        return dimensions;
    }

    @Override
    public float[] embed(String text) {
        float[] vector = new float[dimensions];
        if (text == null) {
            return vector;
        }
        for (String token : text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (token.isEmpty()) {
                continue;
            }
            int hash = fnv1a(token);
            int slot = Math.floorMod(hash, dimensions);
            float sign = ((hash * 0x9E3779B1) >>> 31) == 0 ? 1f : -1f;
            vector[slot] += sign;
        }

        double sumOfSquares = 0;
        for (float v : vector) {
            sumOfSquares += v * v;
        }
        if (sumOfSquares > 0) {
            float norm = (float) Math.sqrt(sumOfSquares);
            for (int i = 0; i < vector.length; i++) {
                vector[i] /= norm;
            }
        }
        return vector;
    }

    private static int fnv1a(String s) {
        int hash = 0x811C9DC5;
        for (int i = 0; i < s.length(); i++) {
            hash ^= s.charAt(i);
            hash *= 0x01000193;
        }
        return hash;
    }
}
