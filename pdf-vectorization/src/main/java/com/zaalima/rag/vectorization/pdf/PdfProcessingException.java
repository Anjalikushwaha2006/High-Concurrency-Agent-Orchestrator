package com.zaalima.rag.vectorization.pdf;

/** Thrown when a PDF cannot be turned into text (corrupt, password protected, scanned, too big...). */
public class PdfProcessingException extends RuntimeException {

    public PdfProcessingException(String message) {
        super(message);
    }

    public PdfProcessingException(String message, Throwable cause) {
        super(message, cause);
    }
}
