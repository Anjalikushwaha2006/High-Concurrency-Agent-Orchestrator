package com.zaalima.rag.vectorization.store;

/** A chunk together with its vector, ready to be saved. */
public record StoredChunk(String documentId, String fileName, int chunkIndex, int pageNumber,
                          String text, float[] embedding) {
}
