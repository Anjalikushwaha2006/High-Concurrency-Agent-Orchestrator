package com.zaalima.rag.vectorization.store;

import java.util.List;

/** Where vectors are kept and searched. */
public interface VectorStore {

    /** Length of the vectors this store accepts. */
    int dimensions();

    /**
     * Saves all chunks of a document, replacing anything stored earlier under the same documentId.
     * Re-uploading the same PDF therefore never creates duplicates, and it is all-or-nothing.
     */
    void replaceDocument(String documentId, List<StoredChunk> chunks);

    void deleteDocument(String documentId);

    /** The topK chunks most similar to the query vector, best first. */
    List<RetrievedChunk> search(float[] queryVector, int topK);

    long count();
}
