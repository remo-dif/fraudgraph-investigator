package com.fraudgraph.investigator.dataset;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
@Profile("import")
class ImportReceiptBoundary implements WebMvcConfigurer, HandlerInterceptor {
    private static final String LEASE = ImportReceiptBoundary.class.getName() + ".lease";
    private static final String CORRELATION = ImportReceiptBoundary.class.getName() + ".correlation";
    private static final String AUDITED = ImportReceiptBoundary.class.getName() + ".audited";
    private final Semaphore receipt = new Semaphore(1);

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/datasets", "/api/datasets/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String correlation = UUID.randomUUID().toString();
        request.setAttribute(CORRELATION, correlation);
        response.setHeader("X-Request-Id", correlation);
        return true;
    }

    boolean enter(HttpServletRequest request) {
        if (!receipt.tryAcquire()) {
            return false;
        }
        request.setAttribute(LEASE, Boolean.TRUE);
        return true;
    }

    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response, Object handler,
                           org.springframework.web.servlet.ModelAndView view) throws java.io.IOException {
        if (Boolean.TRUE.equals(request.getAttribute(LEASE))) {
            response.flushBuffer();
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception error) {
        try {
            if (error != null || response.getStatus() >= 400) {
                auditFailure(request, response, response.getStatus());
            }
        } finally {
            if (Boolean.TRUE.equals(request.getAttribute(LEASE))) {
                request.removeAttribute(LEASE);
                receipt.release();
            }
        }
    }

    static void auditFailure(HttpServletRequest request, HttpServletResponse response, int status) {
        if (Boolean.TRUE.equals(request.getAttribute(AUDITED))) {
            return;
        }
        request.setAttribute(AUDITED, Boolean.TRUE);
        Object correlation = request.getAttribute(CORRELATION);
        if (correlation == null) {
            correlation = UUID.randomUUID().toString();
            response.setHeader("X-Request-Id", correlation.toString());
        }
        LoggerFactory.getLogger(ImportReceiptBoundary.class).warn(
                "Synthetic dataset request failed: requestId={} status={}", correlation, status);
    }
}
