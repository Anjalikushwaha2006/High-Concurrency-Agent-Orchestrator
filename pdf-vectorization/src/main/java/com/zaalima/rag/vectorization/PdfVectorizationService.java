package com.zaalima.rag.vectorization;

import com.zaalima.rag.vectorization.chunk.TextChunk;
import com.zaalima.rag.vectorization.chunk.TextChunker;
import com.zaalima.rag.vectorization.embed.Embedder;
import com.zaalima.rag.vectorization.embed.MiniLmEmbedder;
import com.zaalima.rag.vectorization.pdf.ExtractedDocument;
import com.zaalima.rag.vectorization.pdf.PdfTextExtractor;
import com.zaalima.rag.vectorization.store.PgVectorStore;
import com.zaalima.rag.vectorization.store.RetrievedChunk;
import com.zaalima.rag.vectorization.store.StoredChunk;
import com.zaalima.rag.vectorization.store.VectorStore;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * The one class other team members need.
 *
 * <pre>
 * Anjali's S3 trigger  --&gt;  service.ingest(fileName, pdfBytes)       (PDF -&gt; text -&gt; chunks -&gt; vectors -&gt; store)
 * RAG / chat pipeline  --&gt;  service.search("question", 5)            (returns the best matching chunks)
 * </pre>
 */
public final class PdfVectorizationService {

    private final PdfTextExtractor extractor;
    private final TextChunker chunker;
    private final Embedder embedder;
    private final VectorStore store;

    public PdfVectorizationService(PdfTextExtractor extractor, TextChunker chunker,
                                   Embedder embedder, VectorStore store) {
        if (embedder.dimensions() != store.dimensions()) {
            throw new IllegalArgumentException("The embedder makes " + embedder.dimensions()
                    + "-dimension vectors but the store expects " + store.dimensions());
        }
        this.extractor = extractor;
        this.chunker = chunker;
        this.embedder = embedder;
        this.store = store;
    }

    /** Production setup: PDFBox + local MiniLM embeddings + PostgreSQL/pgvector. Creates the table if needed. */
    public static PdfVectorizationService withPgVector(DataSource dataSource) {
        PgVectorStore store = new PgVectorStore(dataSource, MiniLmEmbedder.DIMENSIONS);
        store.initSchema();
        return new PdfVectorizationService(new PdfTextExtractor(), new TextChunker(), new MiniLmEmbedder(), store);
    }

    /** The document id is the SHA-256 of the file, so uploading the same PDF twice replaces, not duplicates. */
    public IngestResult ingest(String fileName, byte[] pdf) {
        if (pdf == null || pdf.length == 0) {
            // let the extractor produce the standard "PDF is empty" error
            return ingest("empty", fileName, pdf);
        }
        return ingest(sha256(pdf), fileName, pdf);
    }

    public IngestResult ingest(String documentId, String fileName, byte[] pdf) {
        if (documentId == null || documentId.isBlank()) {
            throw new IllegalArgumentException("documentId is required");
        }
        String name = (fileName == null || fileName.isBlank()) ? "unknown.pdf" : fileName;

        ExtractedDocument document = extractor.extract(pdf);
        List<TextChunk> chunks = chunker.chunk(document.pages());

        // Embed everything first; only then touch the database, so a failure leaves old data intact.
        List<StoredChunk> stored = new ArrayList<>(chunks.size());
        for (TextChunk chunk : chunks) {
            stored.add(new StoredChunk(documentId, name, chunk.index(), chunk.pageNumber(),
                    chunk.text(), embedder.embed(chunk.text())));
        }
        store.replaceDocument(documentId, stored);
        return new IngestResult(documentId, name, document.pageCount(), stored.size());
    }

    /** Retrieval for the RAG pipeline: the topK chunks closest in meaning to the question. */
    public List<RetrievedChunk> search(String question, int topK) {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("question is required");
        }
        return store.search(embedder.embed(question), topK);
    }

    public void delete(String documentId) {
        store.deleteDocument(documentId);
    }

    private static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
