package com.fraudgraph.investigator.dataset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ImportReceiptBoundaryTest {
    @Test
    void keepsDeletionOutDuringFlushAndReleasesAfterCompletion() throws Exception {
        var boundary = new ImportReceiptBoundary();
        var publication = new MockHttpServletRequest("POST", "/api/datasets/id/versions");
        var deletion = new MockHttpServletRequest("DELETE", "/api/datasets/id");
        var response = new MockHttpServletResponse() {
            @Override
            public void flushBuffer() {
                assertThat(boundary.enter(deletion)).isFalse();
                super.flushBuffer();
            }
        };
        assertThat(boundary.enter(publication)).isTrue();
        boundary.postHandle(publication, response, this, null);
        assertThat(boundary.enter(deletion)).isFalse();
        boundary.afterCompletion(publication, response, this, null);
        assertThat(boundary.enter(deletion)).isTrue();
        boundary.afterCompletion(deletion, new MockHttpServletResponse(), this, null);
    }

    @Test
    void releasesPermitWhenResponseFlushFails() {
        var boundary = new ImportReceiptBoundary();
        var publication = new MockHttpServletRequest("POST", "/api/datasets/id/versions");
        var deletion = new MockHttpServletRequest("DELETE", "/api/datasets/id");
        var response = org.mockito.Mockito.mock(jakarta.servlet.http.HttpServletResponse.class);
        var failure = new IOException("Synthetic connection failure");
        try {
            org.mockito.Mockito.doThrow(failure).when(response).flushBuffer();
        } catch (IOException unexpected) {
            throw new AssertionError(unexpected);
        }
        boundary.preHandle(publication, response, this);
        assertThat(boundary.enter(publication)).isTrue();
        assertThatThrownBy(() -> boundary.postHandle(publication, response, this, null)).isSameAs(failure);
        assertThat(boundary.enter(deletion)).isFalse();
        boundary.afterCompletion(publication, response, this, failure);
        assertThat(boundary.enter(deletion)).isTrue();
        boundary.afterCompletion(deletion, new MockHttpServletResponse(), this, null);
    }
}
