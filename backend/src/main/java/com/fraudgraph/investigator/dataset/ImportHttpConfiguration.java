package com.fraudgraph.investigator.dataset;

import org.apache.coyote.http11.AbstractHttp11Protocol;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration(proxyBeanMethods = false)
@Profile("import")
class ImportHttpConfiguration {
    @Bean
    WebServerFactoryCustomizer<TomcatServletWebServerFactory> uploadIdleTimeout() {
        return factory -> factory.addConnectorCustomizers(connector -> {
            if (connector.getProtocolHandler() instanceof AbstractHttp11Protocol<?> protocol) {
                protocol.setDisableUploadTimeout(false);
                protocol.setConnectionUploadTimeout(2_000);
            } else {
                throw new IllegalStateException("Import requires an HTTP connector with upload timeouts");
            }
        });
    }
}
