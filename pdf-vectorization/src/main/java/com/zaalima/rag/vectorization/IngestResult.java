package com.zaalima.rag.vectorization;

/** What happened when a PDF was ingested. */
public record IngestResult(String documentId, String fileName, int pages, int chunks) {
}
