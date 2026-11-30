package com.zaalima.rag.vectorization.embed;

/** Turns text into a vector (a list of numbers) so that similar meanings end up close together. */
public interface Embedder {

    /** Length of every vector this embedder returns. */
    int dimensions();

    float[] embed(String text);
}
