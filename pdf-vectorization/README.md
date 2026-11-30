# pdf-vectorization (Week 3 – Member 4)

Turns an uploaded PDF into searchable vectors for the RAG pipeline.

```
PDF bytes ──► PdfTextExtractor ──► TextChunker ──► Embedder ──► VectorStore (PostgreSQL + pgvector)
              (Apache PDFBox)      (800 chars,     (all-MiniLM-   replaceDocument(...)
               text per page        100 overlap,    L6-v2, free,
                                    page numbers)   local, 384-d)

question ─────────────────────────► Embedder ──► VectorStore.search ──► best chunks (text, page, score)
```

| Part | Class | Notes |
|---|---|---|
| PDF text extraction | `pdf/PdfTextExtractor` | PDFBox 3. Rejects empty, corrupt, password-protected, >50 MB and image-only (scanned) PDFs with a clear `PdfProcessingException`. |
| Chunking | `chunk/TextChunker` | Cuts at paragraph, then sentence, then space. Chunks never cross a page, so every chunk has an exact page number. |
| Embeddings | `embed/MiniLmEmbedder` | LangChain4j `all-MiniLM-L6-v2`, runs inside the JVM: **free, no API key, no network**. 384 dimensions. `HashingEmbedder` is a dependency-free stand-in for tests. |
| Vector storage | `store/PgVectorStore` | Plain JDBC → works from Spring Boot, Quarkus or `main()`. HNSW index, cosine similarity. `InMemoryVectorStore` for tests/demos. |
| Glue | `PdfVectorizationService` | The one class teammates call. |

## Hand-off: how teammates use it

```java
// once, at start-up (creates the table if missing)
PdfVectorizationService rag = PdfVectorizationService.withPgVector(dataSource);

// Anjali – S3 monitoring: a new PDF arrived
IngestResult r = rag.ingest("handbook.pdf", pdfBytes);   // r.documentId(), r.pages(), r.chunks()

// Retrieval for the RAG / chat pipeline (Sumaya's Lambda, Heena's conversational memory)
List<RetrievedChunk> hits = rag.search("What is the refund policy?", 5);
// each hit: text(), pageNumber(), fileName(), documentId(), score()  (cosine, 1.0 = best)
```

* The document id is the SHA-256 of the file, so ingesting the same PDF again **replaces** its chunks (no duplicates). Use `ingest(documentId, fileName, bytes)` to choose your own id (for example the S3 object key).
* Saving is all-or-nothing: vectors are computed first, then one database transaction replaces the old chunks.
* Table `document_chunks(id, document_id, file_name, chunk_index, page_number, content, embedding vector(384), created_at)`.
  If the team switches to another embedding model, the vector size changes: create the store with the new size and a new table name.

## Run it

Needs Java 21 and Maven. The database is only needed for `PgVectorStoreTest` and the CLI.

```bash
cd pdf-vectorization
docker compose up -d                 # PostgreSQL 16 + pgvector on localhost:5432 (db ragdb, user/pass postgres)
mvn clean test                       # all tests – the first run downloads the dependencies and the embedding model jar
```

`PgVectorStoreTest` is **skipped** (not failed) when no database is reachable, so run the tests once with
`docker compose up -d` and check the summary says `Skipped: 0`.

Try it by hand:

```bash
mvn -q compile exec:java -Dexec.args="ingest /path/to/file.pdf"
mvn -q compile exec:java -Dexec.args="search 'what is the refund policy' 3"
```

Database settings: `DB_URL`, `DB_USER`, `DB_PASSWORD` (defaults match `docker-compose.yml`).

## Tests

| Test class | What it proves |
|---|---|
| `PdfTextExtractorTest` | real PDFs generated with PDFBox: per-page text, blank page, no-text/corrupt/empty/too-large rejected |
| `TextChunkerTest` | size limit, sentence boundaries, overlap, no text lost, page numbers, no endless loop on text without spaces |
| `HashingEmbedderTest`, `MiniLmEmbedderTest` | vector size/normalisation; the real model puts a "money back" question closer to a refund sentence than to a cafeteria sentence |
| `InMemoryVectorStoreTest`, `PgVectorStoreTest` | ranking, replace-without-duplicates, delete, rollback on failure, SQL-injection-safe text, bad input |
| `PdfVectorizationServiceTest` | whole pipeline: PDF → vectors → search returns the correct page |

## Known limits

* Scanned PDFs (pictures of text) have no text layer → rejected with a clear message; they would need OCR (for example Tesseract), not done here.
* MiniLM reads about 256 tokens (~1000 characters) per text, so the default chunk is 800 characters. Longer chunks would be cut off by the model.
* The model is English-focused; for other languages a multilingual embedding model is needed.
