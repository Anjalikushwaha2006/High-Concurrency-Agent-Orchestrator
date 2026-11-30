package com.zaalima.rag.vectorization.store;

/** Small vector helpers shared by the stores. */
final class VectorMath {

    private VectorMath() {
    }

    static double cosine(float[] a, float[] b) {
        double dot = 0;
        double normA = 0;
        double normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot += (double) a[i] * b[i];
            normA += (double) a[i] * a[i];
            normB += (double) b[i] * b[i];
        }
        if (normA == 0 || normB == 0) {
            return 0;
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    /** Rejects the wrong length and NaN/Infinity, which a database cannot store. */
    static void check(float[] vector, int expectedDimensions) {
        if (vector == null || vector.length != expectedDimensions) {
            throw new IllegalArgumentException("Vector must have " + expectedDimensions + " dimensions but has "
                    + (vector == null ? "null" : vector.length));
        }
        for (float v : vector) {
            if (Float.isNaN(v) || Float.isInfinite(v)) {
                throw new IllegalArgumentException("Vector contains NaN or Infinity");
            }
        }
    }

    static void checkTopK(int topK) {
        if (topK < 1 || topK > 100) {
            throw new IllegalArgumentException("topK must be between 1 and 100");
        }
    }
}
