package com.zaalima.rag.vectorization;

import com.zaalima.rag.vectorization.store.RetrievedChunk;
import org.postgresql.ds.PGSimpleDataSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Command line demo, handy for showing the module working:
 * <pre>
 * mvn -q compile exec:java -Dexec.args="ingest my.pdf"
 * mvn -q compile exec:java -Dexec.args="search 'what is the refund policy' 3"
 * </pre>
 * Database settings come from DB_URL, DB_USER, DB_PASSWORD (defaults match docker-compose.yml).
 */
public final class VectorizationCli {

    private VectorizationCli() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("Usage: ingest <file.pdf>   |   search <question> [topK]");
            System.exit(1);
        }

        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setURL(env("DB_URL", "jdbc:postgresql://localhost:5432/ragdb"));
        dataSource.setUser(env("DB_USER", "postgres"));
        dataSource.setPassword(env("DB_PASSWORD", "postgres"));
        PdfVectorizationService service = PdfVectorizationService.withPgVector(dataSource);

        switch (args[0]) {
            case "ingest" -> {
                Path file = Path.of(args[1]);
                IngestResult result = service.ingest(file.getFileName().toString(), Files.readAllBytes(file));
                System.out.println("Stored " + result.chunks() + " chunks from " + result.pages()
                        + " pages (documentId " + result.documentId() + ")");
            }
            case "search" -> {
                int topK = args.length > 2 ? Integer.parseInt(args[2]) : 3;
                List<RetrievedChunk> hits = service.search(args[1], topK);
                for (RetrievedChunk hit : hits) {
                    System.out.printf("%.3f  %s page %d%n    %s%n", hit.score(), hit.fileName(),
                            hit.pageNumber(), hit.text());
                }
            }
            default -> {
                System.err.println("Unknown command: " + args[0]);
                System.exit(1);
            }
        }
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }
}
