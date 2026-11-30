package com.zaalima.rag.vectorization.store;

/** A database problem while saving or searching vectors. */
public class VectorStoreException extends RuntimeException {

    public VectorStoreException(String message, Throwable cause) {
        super(message, cause);
    }
}
