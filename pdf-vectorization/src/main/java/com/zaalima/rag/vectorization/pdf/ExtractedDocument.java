package com.zaalima.rag.vectorization.pdf;

import java.util.List;

/**
 * Text pulled out of a PDF, one entry per page (index 0 = page 1).
 * A page without text (for example a scanned image) is an empty string.
 */
public record ExtractedDocument(List<String> pages) {

    public ExtractedDocument {
        pages = List.copyOf(pages);
    }

    public int pageCount() {
        return pages.size();
    }
}
