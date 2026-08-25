package com.rikkeipay.config;

import com.langfuse.client.LangfuseClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configuration class initializing the LangfuseClient Bean.
 * Reads host, publicKey, and secretKey from application.yml.
 */
@Configuration
public class LangfuseConfig {

    private static final Logger log = LoggerFactory.getLogger(LangfuseConfig.class);

    @Value("${rikkeipay.langfuse.host:http://localhost:3000}")
    private String host;

    @Value("${rikkeipay.langfuse.public-key:pk-lf-1234567890}")
    private String publicKey;

    @Value("${rikkeipay.langfuse.secret-key:sk-lf-0987654321}")
    private String secretKey;

    @Bean
    public LangfuseClient langfuseClient() {
        log.info("[LangfuseConfig] Initializing LangfuseClient bean with Host: {}, PublicKey: {}", host, publicKey);
        return LangfuseClient.builder()
                .url(host)
                .credentials(publicKey, secretKey)
                .build();
    }
}
