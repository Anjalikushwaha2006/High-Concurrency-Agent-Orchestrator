package com.zaalima.rag.vectorization.store;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Stores vectors in PostgreSQL with the pgvector extension and searches them by cosine distance.
 *
 * <p>Table layout (created by {@link #initSchema()}):
 * <pre>
 * document_chunks(id, document_id, file_name, chunk_index, page_number, content, embedding vector(N), created_at)
 * </pre>
 * Search uses pgvector's {@code <=>} cosine-distance operator with an HNSW index.
 * Only plain JDBC is used, so this works the same from Spring Boot, Quarkus or a main() method.
 */
public final class PgVectorStore implements VectorStore {

    private static final Pattern IDENTIFIER = Pattern.compile("[a-z_][a-z0-9_]{0,40}");

    private final DataSource dataSource;
    private final int dimensions;
    private final String table;

    public PgVectorStore(DataSource dataSource, int dimensions) {
        this(dataSource, dimensions, "document_chunks");
    }

    /** @param table lower-case letters, digits and underscores only (it is placed into SQL text) */
    public PgVectorStore(DataSource dataSource, int dimensions, String table) {
        if (dataSource == null) {
            throw new IllegalArgumentException("dataSource is required");
        }
        if (dimensions <= 0 || dimensions > 2000) {
            throw new IllegalArgumentException("dimensions must be between 1 and 2000");
        }
        if (table == null || !IDENTIFIER.matcher(table).matches()) {
            throw new IllegalArgumentException("Invalid table name: " + table);
        }
        this.dataSource = dataSource;
        this.dimensions = dimensions;
        this.table = table;
    }

    @Override
    public int dimensions() {
        return dimensions;
    }

    /** Creates the extension, table and index if they do not exist yet. Safe to call every start-up. */
    public void initSchema() {
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
            s.execute("CREATE EXTENSION IF NOT EXISTS vector");
            s.execute("CREATE TABLE IF NOT EXISTS " + table + " ("
                    + "id BIGSERIAL PRIMARY KEY, "
                    + "document_id TEXT NOT NULL, "
                    + "file_name TEXT NOT NULL, "
                    + "chunk_index INT NOT NULL, "
                    + "page_number INT NOT NULL, "
                    + "content TEXT NOT NULL, "
                    + "embedding vector(" + dimensions + ") NOT NULL, "
                    + "created_at TIMESTAMPTZ NOT NULL DEFAULT now(), "
                    + "UNIQUE (document_id, chunk_index))");
            s.execute("CREATE INDEX IF NOT EXISTS " + table + "_embedding_idx ON " + table
                    + " USING hnsw (embedding vector_cosine_ops)");
        } catch (SQLException e) {
            throw new VectorStoreException("Could not create the vector table", e);
        }
    }

    @Override
    public void replaceDocument(String documentId, List<StoredChunk> chunks) {
        for (StoredChunk chunk : chunks) {
            VectorMath.check(chunk.embedding(), dimensions);
        }
        String insert = "INSERT INTO " + table
                + " (document_id, file_name, chunk_index, page_number, content, embedding) "
                + "VALUES (?, ?, ?, ?, ?, ?::vector)";
        try (Connection c = dataSource.getConnection()) {
            boolean oldAutoCommit = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                try (PreparedStatement delete = c.prepareStatement("DELETE FROM " + table + " WHERE document_id = ?")) {
                    delete.setString(1, documentId);
                    delete.executeUpdate();
                }
                try (PreparedStatement ps = c.prepareStatement(insert)) {
                    for (StoredChunk chunk : chunks) {
                        ps.setString(1, chunk.documentId());
                        ps.setString(2, chunk.fileName());
                        ps.setInt(3, chunk.chunkIndex());
                        ps.setInt(4, chunk.pageNumber());
                        ps.setString(5, chunk.text());
                        ps.setString(6, toVectorLiteral(chunk.embedding()));
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
                c.commit();
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            } finally {
                c.setAutoCommit(oldAutoCommit);
            }
        } catch (SQLException e) {
            throw new VectorStoreException("Could not save the chunks of document " + documentId, e);
        }
    }

    @Override
    public void deleteDocument(String documentId) {
        try (Connection c = dataSource.getConnection();
             PreparedStatement ps = c.prepareStatement("DELETE FROM " + table + " WHERE document_id = ?")) {
            ps.setString(1, documentId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new VectorStoreException("Could not delete document " + documentId, e);
        }
    }

    @Override
    public List<RetrievedChunk> search(float[] queryVector, int topK) {
        VectorMath.check(queryVector, dimensions);
        VectorMath.checkTopK(topK);
        String vector = toVectorLiteral(queryVector);
        String sql = "SELECT document_id, file_name, chunk_index, page_number, content, "
                + "1 - (embedding <=> ?::vector) AS score "
                + "FROM " + table + " ORDER BY embedding <=> ?::vector LIMIT ?";
        try (Connection c = dataSource.getConnection(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, vector);
            ps.setString(2, vector);
            ps.setInt(3, topK);
            List<RetrievedChunk> hits = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    hits.add(new RetrievedChunk(rs.getString("document_id"), rs.getString("file_name"),
                            rs.getInt("chunk_index"), rs.getInt("page_number"), rs.getString("content"),
                            rs.getDouble("score")));
                }
            }
            return hits;
        } catch (SQLException e) {
            throw new VectorStoreException("Vector search failed", e);
        }
    }

    @Override
    public long count() {
        try (Connection c = dataSource.getConnection();
             Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT count(*) FROM " + table)) {
            rs.next();
            return rs.getLong(1);
        } catch (SQLException e) {
            throw new VectorStoreException("Could not count chunks", e);
        }
    }

    /** pgvector text format: [0.1,0.2,0.3] */
    static String toVectorLiteral(float[] vector) {
        StringBuilder sb = new StringBuilder(vector.length * 10).append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(vector[i]);
        }
        return sb.append(']').toString();
    }
}
