package com.fraudgraph.investigator.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class GlobalExceptionHandlerTest {
    private final GlobalExceptionHandler advice = new GlobalExceptionHandler();

    @Test
    void unreadableBodyUsesStableBadRequest() {
        var response = advice.invalidRequestBody();
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().error()).isEqualTo("Invalid request body");
        assertThat(response.getBody().details()).isEmpty();
    }

    @Test
    void unexpectedErrorDoesNotIncludeInternalDetails() {
        var response = advice.generic();
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody().details()).isEmpty();
    }
}
