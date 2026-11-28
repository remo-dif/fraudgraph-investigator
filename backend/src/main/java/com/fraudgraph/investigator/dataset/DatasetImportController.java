package com.fraudgraph.investigator.dataset;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.ByteArrayOutputStream;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("import")
@RequestMapping("/api/datasets")
class DatasetImportController {
    private static final long BODY_BUDGET = Duration.ofSeconds(5).toNanos();
    private final DatasetImport datasets;
    private final ImportReceiptBoundary receipts;
    private final Semaphore admission = new Semaphore(1);

    DatasetImportController(DatasetImport datasets, ImportReceiptBoundary receipts) {
        this.datasets = datasets;
        this.receipts = receipts;
    }

    @PostMapping
    ResponseEntity<?> create() {
        return reply(201, new Created(datasets.createDataset()));
    }

    @PostMapping(value = "/{id}/validation", consumes = "text/csv")
    ResponseEntity<?> validate(@PathVariable UUID id, HttpServletRequest request) {
        return admitted(() -> {
            byte[] bytes = read(request);
            if (!receipts.enter(request)) {
                return busy();
            }
            var result = datasets.validate(id, bytes);
            return reply(result.errors().isEmpty() ? 200 : 422, new Validated(result,
                    CanonicalDataset.MAPPING, CanonicalDataset.CONTRACT));
        });
    }

    @PostMapping(value = "/{id}/versions", consumes = "text/csv")
    ResponseEntity<?> publish(@PathVariable UUID id, HttpServletRequest request,
                              @RequestHeader("X-Source-Namespace") String namespace,
                              @RequestHeader("X-Content-Sha256") String digest,
                              @RequestHeader("X-Mapping-Sha256") String mapping,
                              @RequestHeader("X-Contract-Version") String contract) {
        return admitted(() -> {
            byte[] bytes = read(request);
            if (!receipts.enter(request)) {
                return busy();
            }
            return reply(200, new Published(datasets.publish(id, namespace, bytes, digest, mapping, contract)));
        });
    }

    @DeleteMapping("/{id}")
    ResponseEntity<?> delete(@PathVariable UUID id, HttpServletRequest request) {
        if (!receipts.enter(request)) {
            return busy();
        }
        datasets.delete(id);
        return reply(204, null);
    }

    private static byte[] read(HttpServletRequest request) {
        if (request.getContentLengthLong() > CanonicalDataset.BYTE_LIMIT) {
            throw new TooLarge();
        }
        long started = System.nanoTime();
        try {
            var input = request.getInputStream();
            var body = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (;;) {
                int count = input.read(buffer, 0, Math.min(buffer.length, CanonicalDataset.BYTE_LIMIT + 1 - body.size()));
                if (System.nanoTime() - started >= BODY_BUDGET) {
                    throw new UploadTimeout();
                }
                if (count < 0) {
                    return body.toByteArray();
                }
                if (body.size() + count > CanonicalDataset.BYTE_LIMIT) {
                    throw new TooLarge();
                }
                body.write(buffer, 0, count);
            }
        } catch (IOException failure) {
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof SocketTimeoutException) {
                    throw new UploadTimeout();
                }
            }
            throw new IllegalArgumentException("Unreadable upload");
        }
    }

    private ResponseEntity<?> admitted(Supplier<ResponseEntity<?>> action) {
        if (!admission.tryAcquire()) {
            return busy();
        }
        try {
            return action.get();
        } finally {
            admission.release();
        }
    }

    private static ResponseEntity<?> busy() {
        return reply(429, new ErrorBody("DATASET_BUSY"));
    }

    @ExceptionHandler(DatasetImport.Unavailable.class)
    ResponseEntity<?> unavailable() {
        return reply(404, new ErrorBody("DATASET_UNAVAILABLE"));
    }

    @ExceptionHandler(TooLarge.class)
    ResponseEntity<?> tooLarge() {
        return reply(413, new ErrorBody("UPLOAD_TOO_LARGE"));
    }

    @ExceptionHandler(UploadTimeout.class)
    ResponseEntity<?> uploadTimeout() {
        return reply(408, new ErrorBody("UPLOAD_TIMEOUT"));
    }

    @ExceptionHandler({IllegalArgumentException.class, org.springframework.web.bind.MissingRequestHeaderException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    ResponseEntity<?> invalid() {
        return reply(400, new ErrorBody("INVALID_IMPORT_REQUEST"));
    }

    @ExceptionHandler(IllegalStateException.class)
    ResponseEntity<?> failed() {
        return reply(503, new ErrorBody("DATASET_OPERATION_FAILED"));
    }

    private static ResponseEntity<?> reply(int status, Object body) {
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(body);
    }

    private record Created(UUID datasetId) {}
    private record Published(UUID versionId) {}
    private record Validated(CanonicalDataset.Validation validation, String mappingDigest, String contractVersion) {}
    private record ErrorBody(String code) {}
    private static final class TooLarge extends RuntimeException {}
    private static final class UploadTimeout extends RuntimeException {}
}
