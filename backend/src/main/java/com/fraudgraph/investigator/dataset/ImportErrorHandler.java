package com.fraudgraph.investigator.dataset;

import java.util.Map;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Profile("import")
class ImportErrorHandler {
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<?> unsupported(jakarta.servlet.http.HttpServletRequest request,
                                  jakarta.servlet.http.HttpServletResponse response) {
        ImportReceiptBoundary.auditFailure(request, response, 415);
        return error(415, "UNSUPPORTED_UPLOAD_MEDIA");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<?> unexpected(jakarta.servlet.http.HttpServletRequest request,
                                 jakarta.servlet.http.HttpServletResponse response) {
        ImportReceiptBoundary.auditFailure(request, response, 500);
        return error(500, "IMPORT_REQUEST_FAILED");
    }

    private static ResponseEntity<?> error(int status, String code) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(Map.of("code", code));
    }
}
