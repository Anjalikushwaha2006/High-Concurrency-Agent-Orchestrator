package com.zaalima.rag.vectorization;

import com.zaalima.rag.vectorization.chunk.TextChunker;
import com.zaalima.rag.vectorization.embed.HashingEmbedder;
import com.zaalima.rag.vectorization.pdf.PdfProcessingException;
import com.zaalima.rag.vectorization.pdf.PdfTextExtractor;
import com.zaalima.rag.vectorization.store.InMemoryVectorStore;
import com.zaalima.rag.vectorization.store.RetrievedChunk;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The whole pipeline (real PDF -> text -> chunks -> vectors -> search) with the simple in-memory parts. */
class PdfVectorizationServiceTest {

    private InMemoryVectorStore store;
    private PdfVectorizationService service;

    @BeforeEach
    void setUp() {
        store = new InMemoryVectorStore(128);
        service = new PdfVectorizationService(new PdfTextExtractor(), new TextChunker(),
                new HashingEmbedder(128), store);
    }

    @Test
    void ingestStoresChunksAndSearchFindsTheRightPage() {
        byte[] pdf = TestPdfs.withPages(
                "Refunds are paid back to the customer within ten working days.",
                "The cafeteria serves lunch from noon until two on weekdays.",
                "Passwords must contain at least twelve characters and a number.");

        IngestResult result = service.ingest("handbook.pdf", pdf);

        assertEquals(3, result.pages());
        assertEquals(3, result.chunks());
        assertEquals("handbook.pdf", result.fileName());
        assertEquals(3, store.count());

        List<RetrievedChunk> hits = service.search("when are refunds paid back", 1);
        assertEquals(1, hits.size());
        assertEquals(1, hits.get(0).pageNumber());
        assertTrue(hits.get(0).text().contains("Refunds"));
        assertEquals("handbook.pdf", hits.get(0).fileName());
    }

    @Test
    void ingestingTheSameFileTwiceDoesNotDuplicate() {
        byte[] pdf = TestPdfs.withPages("Same content on one page.");

        IngestResult first = service.ingest("a.pdf", pdf);
        IngestResult second = service.ingest("a.pdf", pdf);

        assertEquals(first.documentId(), second.documentId());
        assertEquals(1, store.count());
    }

    @Test
    void differentFilesGetDifferentIds() {
        IngestResult a = service.ingest("a.pdf", TestPdfs.withPages("Content of the first file."));
        IngestResult b = service.ingest("b.pdf", TestPdfs.withPages("Content of the second file."));

        assertTrue(!a.documentId().equals(b.documentId()));
        assertEquals(2, store.count());
    }

    @Test
    void deleteRemovesTheDocument() {
        IngestResult result = service.ingest("a.pdf", TestPdfs.withPages("Some words to remember."));

        service.delete(result.documentId());

        assertEquals(0, store.count());
    }

    @Test
    void badPdfStoresNothingAndKeepsEarlierData() {
        service.ingest("good.pdf", TestPdfs.withPages("A good document."));

        assertThrows(PdfProcessingException.class,
                () -> service.ingest("bad.pdf", "not a pdf".getBytes(StandardCharsets.UTF_8)));
        assertThrows(PdfProcessingException.class, () -> service.ingest("empty.pdf", new byte[0]));
        assertThrows(PdfProcessingException.class, () -> service.ingest("null.pdf", null));

        assertEquals(1, store.count());
    }

    @Test
    void validatesArguments() {
        assertThrows(IllegalArgumentException.class, () -> service.search("   ", 3));
        assertThrows(IllegalArgumentException.class, () -> service.search(null, 3));
        assertThrows(IllegalArgumentException.class,
                () -> service.ingest(" ", "a.pdf", TestPdfs.withPages("text")));
    }

    @Test
    void embedderAndStoreMustAgreeOnVectorSize() {
        assertThrows(IllegalArgumentException.class, () -> new PdfVectorizationService(
                new PdfTextExtractor(), new TextChunker(), new HashingEmbedder(64), new InMemoryVectorStore(128)));
    }
}
