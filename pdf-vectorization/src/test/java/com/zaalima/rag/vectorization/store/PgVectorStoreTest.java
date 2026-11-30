package com.zaalima.rag.vectorization.store;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs against a real PostgreSQL with pgvector. Start it with:  docker compose up -d
 * (settings can be changed with PG_TEST_URL / PG_TEST_USER / PG_TEST_PASSWORD).
 * If no database is reachable the tests are SKIPPED, not failed - so always run once with the database up.
 * Every run uses its own temporary table and drops it afterwards.
 */
class PgVectorStoreTest {

    private PGSimpleDataSource dataSource;
    private String table;
    private PgVectorStore store;

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    @BeforeEach
    void connect() {
        dataSource = new PGSimpleDataSource();
        dataSource.setURL(env("PG_TEST_URL", "jdbc:postgresql://localhost:5432/ragdb"));
        dataSource.setUser(env("PG_TEST_USER", "postgres"));
        dataSource.setPassword(env("PG_TEST_PASSWORD", "postgres"));
        dataSource.setLoginTimeout(3);

        try (Connection ignored = dataSource.getConnection()) {
            // reachable
        } catch (SQLException e) {
            Assumptions.assumeTrue(false, "PostgreSQL not reachable - run 'docker compose up -d': " + e.getMessage());
        }

        table = "test_chunks_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        store = new PgVectorStore(dataSource, 3, table);
        store.initSchema();
    }

    @AfterEach
    void dropTable() throws SQLException {
        if (table != null) {
            try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
                s.execute("DROP TABLE IF EXISTS " + table);
            }
        }
    }

    private static StoredChunk chunk(String doc, int index, String text, float... vector) {
        return new StoredChunk(doc, doc + ".pdf", index, index + 1, text, vector);
    }

    @Test
    void savesAndFindsTheNearestChunkFirst() {
        store.replaceDocument("doc", List.of(
                chunk("doc", 0, "about apples", 1, 0, 0),
                chunk("doc", 1, "about boats", 0, 1, 0),
                chunk("doc", 2, "about cars", 0, 0, 1)));

        List<RetrievedChunk> hits = store.search(new float[]{0.1f, 0.9f, 0}, 2);

        assertEquals(2, hits.size());
        assertEquals("about boats", hits.get(0).text());
        assertEquals(2, hits.get(0).pageNumber());
        assertEquals("doc.pdf", hits.get(0).fileName());
        assertTrue(hits.get(0).score() > hits.get(1).score());
        assertTrue(hits.get(0).score() > 0.9);
    }

    @Test
    void replacingADocumentDoesNotLeaveDuplicates() {
        store.replaceDocument("doc", List.of(chunk("doc", 0, "old a", 1, 0, 0), chunk("doc", 1, "old b", 0, 1, 0)));
        store.replaceDocument("doc", List.of(chunk("doc", 0, "new a", 1, 1, 0)));

        assertEquals(1, store.count());
        assertEquals("new a", store.search(new float[]{1, 1, 0}, 5).get(0).text());
    }

    @Test
    void deleteRemovesOnlyThatDocument() {
        store.replaceDocument("a", List.of(chunk("a", 0, "from a", 1, 0, 0)));
        store.replaceDocument("b", List.of(chunk("b", 0, "from b", 0, 1, 0)));

        store.deleteDocument("a");

        assertEquals(1, store.count());
        assertEquals("b", store.search(new float[]{0, 1, 0}, 5).get(0).documentId());
    }

    @Test
    void failedSaveRollsBackAndKeepsTheOldChunks() {
        store.replaceDocument("doc", List.of(chunk("doc", 0, "keep me", 1, 0, 0)));

        // two chunks with the same chunk_index break the UNIQUE constraint half way through the save
        List<StoredChunk> broken = List.of(chunk("doc", 0, "x", 0, 1, 0), chunk("doc", 0, "y", 0, 0, 1));
        assertThrows(VectorStoreException.class, () -> store.replaceDocument("doc", broken));

        assertEquals(1, store.count());
        assertEquals("keep me", store.search(new float[]{1, 0, 0}, 1).get(0).text());
    }

    @Test
    void textWithQuotesAndUnicodeIsStoredSafely() {
        String tricky = "O'Brien said \"hello\"; DROP TABLE x; -- ñ 日本語";
        store.replaceDocument("doc", List.of(chunk("doc", 0, tricky, 1, 0, 0)));

        assertEquals(tricky, store.search(new float[]{1, 0, 0}, 1).get(0).text());
    }

    @Test
    void rejectsUnsafeTableNames() {
        assertThrows(IllegalArgumentException.class, () -> new PgVectorStore(dataSource, 3, "x; DROP TABLE y"));
        assertThrows(IllegalArgumentException.class, () -> new PgVectorStore(dataSource, 3, "Upper"));
    }
}
