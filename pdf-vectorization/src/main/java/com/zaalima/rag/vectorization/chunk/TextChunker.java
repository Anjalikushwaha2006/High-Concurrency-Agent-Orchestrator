package com.zaalima.rag.vectorization.chunk;

import java.util.ArrayList;
import java.util.List;

/**
 * Cuts page text into overlapping chunks.
 *
 * <p>Why: an embedding model can only read a few hundred words at once, and a search is more
 * precise when each vector describes one small idea. The overlap repeats the end of one chunk at the
 * start of the next so a sentence that falls on a boundary is not lost.
 *
 * <p>Chunks never cross a page, so every chunk has an exact page number (useful for citations).
 * The cut prefers a paragraph break, then a sentence end, then a space, and only cuts a word in half
 * when the text has no spaces at all.
 */
public final class TextChunker {

    public static final int DEFAULT_MAX_CHARS = 800;
    public static final int DEFAULT_OVERLAP_CHARS = 100;

    private final int maxChars;
    private final int overlapChars;

    public TextChunker() {
        this(DEFAULT_MAX_CHARS, DEFAULT_OVERLAP_CHARS);
    }

    public TextChunker(int maxChars, int overlapChars) {
        if (maxChars < 50) {
            throw new IllegalArgumentException("maxChars must be at least 50");
        }
        if (overlapChars < 0 || overlapChars >= maxChars / 2) {
            throw new IllegalArgumentException("overlapChars must be 0 or more and less than half of maxChars");
        }
        this.maxChars = maxChars;
        this.overlapChars = overlapChars;
    }

    /** @param pages text of each page, index 0 = page 1 */
    public List<TextChunk> chunk(List<String> pages) {
        List<TextChunk> chunks = new ArrayList<>();
        int index = 0;
        for (int page = 0; page < pages.size(); page++) {
            for (String piece : split(normalize(pages.get(page)))) {
                chunks.add(new TextChunk(index++, page + 1, piece));
            }
        }
        return chunks;
    }

    /**
     * PDF text has a line break at the end of every printed line. Join those lines back into
     * paragraphs, keeping real blank lines as paragraph breaks ("\n\n").
     */
    static String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String text = raw.replace("\r\n", "\n").replace('\r', '\n').replace(' ', ' ');
        StringBuilder out = new StringBuilder();
        for (String paragraph : text.split("\\n\\s*\\n")) {
            String clean = paragraph.replaceAll("\\s+", " ").strip();
            if (clean.isEmpty()) {
                continue;
            }
            if (out.length() > 0) {
                out.append("\n\n");
            }
            out.append(clean);
        }
        return out.toString();
    }

    private List<String> split(String text) {
        List<String> pieces = new ArrayList<>();
        int length = text.length();
        int start = 0;
        while (start < length) {
            int end = Math.min(start + maxChars, length);
            if (end < length) {
                end = bestBreak(text, start, end);
            }
            String piece = text.substring(start, end).strip();
            if (!piece.isEmpty()) {
                pieces.add(piece);
            }
            if (end >= length) {
                break;
            }

            int next = end - overlapChars;
            if (next <= start) {
                next = end;
            }
            // do not start the next chunk in the middle of a word
            while (next < end && !Character.isWhitespace(text.charAt(next - 1))) {
                next++;
            }
            start = next;
        }
        return pieces;
    }

    /** Finds a nice place to cut in the second half of the window [start, end). */
    private int bestBreak(String text, int start, int end) {
        int minBreak = start + maxChars / 2;

        int paragraph = text.lastIndexOf("\n\n", end - 2);
        if (paragraph >= minBreak) {
            return paragraph;
        }
        for (int i = end - 1; i >= minBreak; i--) {
            char c = text.charAt(i);
            if ((c == '.' || c == '!' || c == '?')
                    && i + 1 < text.length() && Character.isWhitespace(text.charAt(i + 1))) {
                return i + 1;
            }
        }
        int space = text.lastIndexOf(' ', end);
        if (space >= minBreak) {
            return space;
        }
        return end;
    }
}
