package com.zaalima.rag.vectorization.store;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class InMemoryVectorStoreTest {

    private static StoredChunk chunk(String doc, int index, float... vector) {
        return new StoredChunk(doc, doc + ".pdf", index, 1, "text " + doc + index, vector);
    }

    @Test
    void searchReturnsBestMatchFirstAndRespectsTopK() {
        InMemoryVectorStore store = new InMemoryVectorStore(3);
        store.replaceDocument("a", List.of(chunk("a", 0, 1, 0, 0), chunk("a", 1, 0, 1, 0), chunk("a", 2, 0, 0, 1)));

        List<RetrievedChunk> hits = store.search(new float[]{0.9f, 0.1f, 0}, 2);

        assertEquals(2, hits.size());
        assertEquals(0, hits.get(0).chunkIndex());
        assertEquals(1, hits.get(1).chunkIndex());
        assertEquals(true, hits.get(0).score() > hits.get(1).score());
    }

    @Test
    void replacingADocumentRemovesItsOldChunks() {
        InMemoryVectorStore store = new InMemoryVectorStore(2);
        store.replaceDocument("a", List.of(chunk("a", 0, 1, 0), chunk("a", 1, 0, 1)));
        store.replaceDocument("a", List.of(chunk("a", 0, 1, 1)));

        assertEquals(1, store.count());
    }

    @Test
    void deleteRemovesOnlyThatDocument() {
        InMemoryVectorStore store = new InMemoryVectorStore(2);
        store.replaceDocument("a", List.of(chunk("a", 0, 1, 0)));
        store.replaceDocument("b", List.of(chunk("b", 0, 0, 1)));

        store.deleteDocument("a");

        assertEquals(1, store.count());
        assertEquals("b", store.search(new float[]{0, 1}, 5).get(0).documentId());
    }

    @Test
    void rejectsWrongDimensionsAndBadTopK() {
        InMemoryVectorStore store = new InMemoryVectorStore(3);

        assertThrows(IllegalArgumentException.class,
                () -> store.replaceDocument("a", List.of(chunk("a", 0, 1, 0))));
        assertThrows(IllegalArgumentException.class, () -> store.search(new float[]{1, 0}, 3));
        assertThrows(IllegalArgumentException.class, () -> store.search(new float[]{1, 0, 0}, 0));
        assertThrows(IllegalArgumentException.class, () -> store.search(new float[]{1, 0, 0}, 101));
        assertThrows(IllegalArgumentException.class, () -> store.search(new float[]{Float.NaN, 0, 0}, 3));
    }

    @Test
    void searchOnEmptyStoreReturnsNothing() {
        assertEquals(0, new InMemoryVectorStore(3).search(new float[]{1, 0, 0}, 3).size());
    }
}
