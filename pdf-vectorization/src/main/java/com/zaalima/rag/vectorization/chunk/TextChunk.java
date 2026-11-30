package com.zaalima.rag.vectorization.chunk;

/** One piece of a document, small enough to be embedded. pageNumber starts at 1. */
public record TextChunk(int index, int pageNumber, String text) {
}
