package com.fraudgraph.investigator.dataset;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

final class CanonicalDataset {
    static final int BYTE_LIMIT = 64 * 1024;
    static final int ROW_LIMIT = 100;
    static final String CONTRACT = "1";
    static final String MAPPING = digest("canonical-field-to-identical-header:v1".getBytes(StandardCharsets.UTF_8));

    record Validation(String digest, int rows, int events, List<CsvPreviewValidator.Error> errors) {}
    record Parsed(Validation validation, List<CsvPreviewValidator.Row> rows) {}

    static Parsed parse(byte[] bytes) {
        if (bytes.length > BYTE_LIMIT) {
            return new Parsed(new Validation(null, 0, 0, List.of(
                    new CsvPreviewValidator.Error(0, null, CsvPreviewValidator.Code.BYTE_LIMIT))), List.of());
        }
        byte[] snapshot = bytes.clone();
        var rows = new ArrayList<CsvPreviewValidator.Row>();
        try {
            var result = new CsvPreviewValidator().validateCanonical(new ByteArrayInputStream(snapshot), ROW_LIMIT, rows::add);
            return new Parsed(new Validation(result.valid() ? digest(snapshot) : null, result.scannedRows(),
                    result.uniqueEvents(), result.errors()), result.valid() ? List.copyOf(rows) : List.of());
        } catch (IOException failure) {
            throw new IllegalStateException("CSV validation failed");
        }
    }

    private static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("SHA-256 unavailable", failure);
        }
    }
}
