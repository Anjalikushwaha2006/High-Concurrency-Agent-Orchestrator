package com.zaalima.rag.vectorization.pdf;

import com.zaalima.rag.vectorization.TestPdfs;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PdfTextExtractorTest {

    private final PdfTextExtractor extractor = new PdfTextExtractor();

    @Test
    void extractsTextOfEveryPageSeparately() {
        byte[] pdf = TestPdfs.withPages("Alpha page one", "Bravo page two", "Charlie page three");

        ExtractedDocument doc = extractor.extract(pdf);

        assertEquals(3, doc.pageCount());
        assertTrue(doc.pages().get(0).contains("Alpha page one"));
        assertTrue(doc.pages().get(1).contains("Bravo page two"));
        assertTrue(doc.pages().get(2).contains("Charlie page three"));
    }

    @Test
    void blankPageInTheMiddleIsKeptAsEmptyText() {
        ExtractedDocument doc = extractor.extract(TestPdfs.withPages("First", "", "Third"));

        assertEquals(3, doc.pageCount());
        assertTrue(doc.pages().get(1).isBlank());
        assertTrue(doc.pages().get(2).contains("Third"));
    }

    @Test
    void pdfWithoutAnyTextIsRejected() {
        PdfProcessingException e = assertThrows(PdfProcessingException.class,
                () -> extractor.extract(TestPdfs.withPages("", "")));
        assertTrue(e.getMessage().contains("no extractable text"));
    }

    @Test
    void notAPdfIsRejected() {
        byte[] notPdf = "this is just a text file".getBytes(StandardCharsets.UTF_8);
        assertThrows(PdfProcessingException.class, () -> extractor.extract(notPdf));
    }

    @Test
    void emptyAndNullInputAreRejected() {
        assertThrows(PdfProcessingException.class, () -> extractor.extract(new byte[0]));
        assertThrows(PdfProcessingException.class, () -> extractor.extract(null));
    }

    @Test
    void tooLargeFileIsRejectedBeforeParsing() {
        PdfTextExtractor small = new PdfTextExtractor(10);
        PdfProcessingException e = assertThrows(PdfProcessingException.class,
                () -> small.extract(TestPdfs.withPages("Some text")));
        assertTrue(e.getMessage().contains("too large"));
    }
}
