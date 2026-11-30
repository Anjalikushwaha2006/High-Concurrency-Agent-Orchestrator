package com.zaalima.rag.vectorization.store;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Keeps vectors in memory. Nothing is saved to disk: for tests, demos and small experiments. */
public final class InMemoryVectorStore implements VectorStore {

    private final int dimensions;
    private final Map<String, List<StoredChunk>> byDocument = new HashMap<>();

    public InMemoryVectorStore(int dimensions) {
        if (dimensions <= 0) {
            throw new IllegalArgumentException("dimensions must be positive");
        }
        this.dimensions = dimensions;
    }

    @Override
    public int dimensions() {
        return dimensions;
    }

    @Override
    public synchronized void replaceDocument(String documentId, List<StoredChunk> chunks) {
        for (StoredChunk chunk : chunks) {
            VectorMath.check(chunk.embedding(), dimensions);
        }
        byDocument.put(documentId, List.copyOf(chunks));
    }

    @Override
    public synchronized void deleteDocument(String documentId) {
        byDocument.remove(documentId);
    }

    @Override
    public synchronized List<RetrievedChunk> search(float[] queryVector, int topK) {
        VectorMath.check(queryVector, dimensions);
        VectorMath.checkTopK(topK);

        List<RetrievedChunk> hits = new ArrayList<>();
        for (List<StoredChunk> chunks : byDocument.values()) {
            for (StoredChunk c : chunks) {
                hits.add(new RetrievedChunk(c.documentId(), c.fileName(), c.chunkIndex(), c.pageNumber(),
                        c.text(), VectorMath.cosine(queryVector, c.embedding())));
            }
        }
        hits.sort(Comparator.comparingDouble(RetrievedChunk::score).reversed());
        return hits.size() > topK ? new ArrayList<>(hits.subList(0, topK)) : hits;
    }

    @Override
    public synchronized long count() {
        long total = 0;
        for (List<StoredChunk> chunks : byDocument.values()) {
            total += chunks.size();
        }
        return total;
    }
}
