package com.zaalima.rag.vectorization.store;

/**
 * One search hit for the RAG pipeline.
 * score is the cosine similarity: 1.0 = same meaning, 0 = unrelated, higher is better.
 */
public record RetrievedChunk(String documentId, String fileName, int chunkIndex, int pageNumber,
                             String text, double score) {
}
