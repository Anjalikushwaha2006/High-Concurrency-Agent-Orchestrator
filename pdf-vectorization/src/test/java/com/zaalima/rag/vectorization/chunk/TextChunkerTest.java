package com.zaalima.rag.vectorization.chunk;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextChunkerTest {

    private static String sentences(int count) {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= count; i++) {
            sb.append("This is sentence number ").append(i).append(" of the test document. ");
        }
        return sb.toString().strip();
    }

    @Test
    void shortPageBecomesOneChunk() {
        List<TextChunk> chunks = new TextChunker().chunk(List.of("Hello world."));

        assertEquals(1, chunks.size());
        assertEquals("Hello world.", chunks.get(0).text());
        assertEquals(0, chunks.get(0).index());
        assertEquals(1, chunks.get(0).pageNumber());
    }

    @Test
    void longPageIsSplitAndNoChunkIsTooLong() {
        TextChunker chunker = new TextChunker(200, 40);
        List<TextChunk> chunks = chunker.chunk(List.of(sentences(40)));

        assertTrue(chunks.size() > 5);
        for (TextChunk chunk : chunks) {
            assertTrue(chunk.text().length() <= 200, "chunk too long: " + chunk.text().length());
            assertFalse(chunk.text().isBlank());
        }
    }

    @Test
    void chunksPreferToEndAtASentenceBoundary() {
        TextChunker chunker = new TextChunker(200, 40);
        List<TextChunk> chunks = chunker.chunk(List.of(sentences(40)));

        // every chunk except the last should end with a full stop
        for (int i = 0; i < chunks.size() - 1; i++) {
            assertTrue(chunks.get(i).text().endsWith("."), "chunk " + i + " ends with: " + chunks.get(i).text());
        }
    }

    @Test
    void consecutiveChunksOverlap() {
        TextChunker chunker = new TextChunker(200, 60);
        List<TextChunk> chunks = chunker.chunk(List.of(sentences(30)));

        for (int i = 0; i < chunks.size() - 1; i++) {
            String current = chunks.get(i).text();
            String next = chunks.get(i + 1).text();
            String firstWordsOfNext = next.substring(0, Math.min(15, next.length()));
            assertTrue(current.contains(firstWordsOfNext),
                    "chunk " + (i + 1) + " should start with text repeated from chunk " + i);
        }
    }

    @Test
    void noTextIsLost() {
        TextChunker chunker = new TextChunker(200, 40);
        String text = sentences(30);
        List<TextChunk> chunks = chunker.chunk(List.of(text));

        for (int i = 1; i <= 30; i++) {
            String marker = "sentence number " + i + " ";
            assertTrue(chunks.stream().anyMatch(c -> c.text().contains(marker)), "missing " + marker);
        }
    }

    @Test
    void pageNumbersAndIndexesAreCorrectAndChunksNeverCrossPages() {
        TextChunker chunker = new TextChunker(200, 40);
        List<TextChunk> chunks = chunker.chunk(List.of("Page one text.", "", sentences(20)));

        assertEquals(1, chunks.get(0).pageNumber());
        assertEquals("Page one text.", chunks.get(0).text());
        // the blank page 2 produces nothing; the rest belongs to page 3
        for (int i = 1; i < chunks.size(); i++) {
            assertEquals(3, chunks.get(i).pageNumber());
        }
        for (int i = 0; i < chunks.size(); i++) {
            assertEquals(i, chunks.get(i).index());
        }
    }

    @Test
    void lineBreaksInsideAParagraphAreJoinedButBlankLinesStayParagraphBreaks() {
        String normalized = TextChunker.normalize("first line\nsecond   line\r\n\r\nnew paragraph\n");
        assertEquals("first line second line\n\nnew paragraph", normalized);
    }

    @Test
    void textWithoutSpacesStillTerminatesAndRespectsTheLimit() {
        TextChunker chunker = new TextChunker(100, 20);
        List<TextChunk> chunks = chunker.chunk(List.of("x".repeat(1000)));

        assertTrue(chunks.size() >= 10);
        for (TextChunk chunk : chunks) {
            assertTrue(chunk.text().length() <= 100);
        }
    }

    @Test
    void blankAndNullPagesGiveNoChunks() {
        assertTrue(new TextChunker().chunk(List.of("", "   \n  ")).isEmpty());
        assertTrue(new TextChunker().chunk(java.util.Arrays.asList((String) null)).isEmpty());
    }

    @Test
    void rejectsBadSettings() {
        assertThrows(IllegalArgumentException.class, () -> new TextChunker(10, 0));
        assertThrows(IllegalArgumentException.class, () -> new TextChunker(100, -1));
        assertThrows(IllegalArgumentException.class, () -> new TextChunker(100, 50));
    }
}
