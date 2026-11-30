package com.zaalima.rag.vectorization.pdf;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Extracts the text of every page of a PDF using Apache PDFBox. */
public final class PdfTextExtractor {

    public static final int DEFAULT_MAX_BYTES = 50 * 1024 * 1024;

    private final int maxBytes;

    public PdfTextExtractor() {
        this(DEFAULT_MAX_BYTES);
    }

    public PdfTextExtractor(int maxBytes) {
        if (maxBytes <= 0) {
            throw new IllegalArgumentException("maxBytes must be positive");
        }
        this.maxBytes = maxBytes;
    }

    public ExtractedDocument extract(byte[] pdf) {
        if (pdf == null || pdf.length == 0) {
            throw new PdfProcessingException("The PDF is empty");
        }
        if (pdf.length > maxBytes) {
            throw new PdfProcessingException(
                    "The PDF is too large (" + pdf.length + " bytes, limit is " + maxBytes + ")");
        }

        try (PDDocument document = Loader.loadPDF(pdf)) {
            int pageCount = document.getNumberOfPages();
            if (pageCount == 0) {
                throw new PdfProcessingException("The PDF has no pages");
            }

            PDFTextStripper stripper = new PDFTextStripper();
            List<String> pages = new ArrayList<>(pageCount);
            boolean anyText = false;
            for (int page = 1; page <= pageCount; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = stripper.getText(document);
                if (text == null) {
                    text = "";
                }
                if (!text.isBlank()) {
                    anyText = true;
                }
                pages.add(text);
            }

            if (!anyText) {
                throw new PdfProcessingException(
                        "The PDF has no extractable text (it may be a scanned document that needs OCR)");
            }
            return new ExtractedDocument(pages);
        } catch (InvalidPasswordException e) {
            throw new PdfProcessingException("The PDF is password protected", e);
        } catch (IOException e) {
            throw new PdfProcessingException("Could not read the PDF: " + e.getMessage(), e);
        }
    }
}
