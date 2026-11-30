package com.zaalima.rag.vectorization.embed;

import dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel;

/**
 * Free local embeddings with the all-MiniLM-L6-v2 model (LangChain4j + ONNX).
 * The model file is inside the dependency jar, so there is no API key, no account and no network call.
 * It produces 384-dimension vectors and reads about 256 tokens (roughly 1000 characters) per text,
 * which is why the default chunk size is 800 characters.
 */
public final class MiniLmEmbedder implements Embedder {

    public static final int DIMENSIONS = 384;

    private final AllMiniLmL6V2EmbeddingModel model = new AllMiniLmL6V2EmbeddingModel();

    @Override
    public int dimensions() {
        return DIMENSIONS;
    }

    @Override
    public float[] embed(String text) {
        return model.embed(text).content().vector();
    }
}
