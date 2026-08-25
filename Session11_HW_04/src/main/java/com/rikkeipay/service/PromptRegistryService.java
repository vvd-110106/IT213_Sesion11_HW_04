package com.rikkeipay.service;

import com.langfuse.client.LangfuseClient;
import com.langfuse.client.resources.prompts.requests.GetPromptRequest;
import com.langfuse.client.resources.prompts.types.ChatPrompt;
import com.langfuse.client.resources.prompts.types.Prompt;
import com.langfuse.client.resources.prompts.types.TextPrompt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Service managing Prompt Registry from Langfuse with 4-Layer Architecture:
 * Layer 1 - Remote Fetch (Langfuse SDK)
 * Layer 2 - In-Memory Caching (TTL-based)
 * Layer 3 - Defensive Fallback Strategy
 * Layer 4 - Dynamic Variable Compilation
 */
@Service
public class PromptRegistryService {

    private static final Logger log = LoggerFactory.getLogger(PromptRegistryService.class);

    public static final String DEFAULT_FALLBACK_PROMPT =
            "Bạn là Trợ lý Ảo Ngân hàng RikkeiPay phục vụ khách hàng {{user_name}}. " +
            "Số dư tài khoản hiện tại: {{current_balance}} VND. " +
            "Quy định chuyển tiền: {{bank_policy}}. " +
            "Hãy hỗ trợ khách hàng một cách lịch sự, chính xác và bảo mật.";

    private final LangfuseClient langfuseClient;

    @Value("${rikkeipay.langfuse.cache-ttl-seconds:60}")
    private long cacheTtlSeconds;

    @Value("${rikkeipay.langfuse.prompt-label:production}")
    private String promptLabel;

    private boolean simulateOffline = false;

    // In-memory Cache storage using ConcurrentHashMap
    private final Map<String, CachedPromptEntry> cache = new ConcurrentHashMap<>();

    public PromptRegistryService(LangfuseClient langfuseClient) {
        this.langfuseClient = langfuseClient;
    }

    /**
     * Main method to retrieve and compile prompt template.
     *
     * @param promptName Name of the prompt in registry (e.g. banking_transfer_prompt)
     * @param variables  Map of contextual values to substitute in placeholders {{key}}
     * @return Rendered prompt string ready for LLM call
     */
    public String getPrompt(String promptName, Map<String, Object> variables) {
        long startTime = System.nanoTime();
        String rawTemplate = getRawTemplateWithCachingAndFallback(promptName);
        long totalFetchMs = (System.nanoTime() - startTime) / 1_000_000;

        String compiledPrompt = compileVariables(rawTemplate, variables);
        log.info("[PROMPT RESOLVED] Prompt Name: '{}' | Total Processing Latency: {} ms", promptName, totalFetchMs);
        return compiledPrompt;
    }

    /**
     * Executes Layer 1, 2, and 3: Cache Check -> Remote Fetch -> Defensive Fallback.
     */
    private String getRawTemplateWithCachingAndFallback(String promptName) {
        long now = System.currentTimeMillis();

        // Tầng 2 - In-Memory Cache Check
        CachedPromptEntry cached = cache.get(promptName);
        if (cached != null && now < cached.expireAtEpochMs) {
            long remainingSec = (cached.expireAtEpochMs - now) / 1000;
            log.info("[CACHE HIT] Prompt '{}' loaded from In-Memory Cache (TTL remaining: {}s). Latency ~0ms.",
                    promptName, remainingSec);
            return cached.rawTemplate;
        }

        if (cached != null) {
            log.info("[CACHE EXPIRED] Cache entry for prompt '{}' expired. Re-fetching from Langfuse Server...", promptName);
        } else {
            log.info("[CACHE MISS] Prompt '{}' not in cache. Fetching from Langfuse Remote Registry...", promptName);
        }

        // Tầng 1 - Remote Fetch with Tầng 3 - Defensive Fallback
        if (simulateOffline) {
            log.warn("[DEFENSIVE FALLBACK] Simulation offline active for prompt '{}'. Switching to DEFAULT_FALLBACK_PROMPT.", promptName);
            long expireAt = now + (cacheTtlSeconds * 1000);
            cache.put(promptName, new CachedPromptEntry(DEFAULT_FALLBACK_PROMPT, expireAt));
            return DEFAULT_FALLBACK_PROMPT;
        }

        try {
            long fetchStart = System.currentTimeMillis();
            GetPromptRequest request = GetPromptRequest.builder()
                    .label(promptLabel)
                    .build();

            Prompt prompt = langfuseClient.prompts().get(promptName, request);
            String rawTemplate = extractRawPromptText(prompt);
            long fetchDurationMs = System.currentTimeMillis() - fetchStart;

            if (rawTemplate != null && !rawTemplate.isBlank()) {
                log.info("[REMOTE FETCH SUCCESS] Prompt '{}' fetched from Langfuse Server in {} ms (Label: '{}'). Updating cache with TTL {}s.",
                        promptName, fetchDurationMs, promptLabel, cacheTtlSeconds);

                long expireAt = now + (cacheTtlSeconds * 1000);
                cache.put(promptName, new CachedPromptEntry(rawTemplate, expireAt));
                return rawTemplate;
            } else {
                log.warn("[REMOTE FETCH NULL] Remote prompt '{}' returned empty template. Activating Fallback.", promptName);
            }
        } catch (Exception e) {
            log.warn("[DEFENSIVE FALLBACK ACTIVATED] Unable to fetch prompt '{}' from Langfuse Server (Cause: {}). Fallback to DEFAULT_FALLBACK_PROMPT.",
                    promptName, e.getMessage());
        }

        // Cache Fallback Prompt to prevent hammering offline server
        long expireAt = now + (cacheTtlSeconds * 1000);
        cache.put(promptName, new CachedPromptEntry(DEFAULT_FALLBACK_PROMPT, expireAt));
        return DEFAULT_FALLBACK_PROMPT;
    }

    /**
     * Tầng 4 - Compile Variables
     * Replaces {{variable_name}} placeholders with actual values from variable map.
     */
    public String compileVariables(String template, Map<String, Object> variables) {
        if (template == null) return "";
        if (variables == null || variables.isEmpty()) return template;

        Matcher matcher = Pattern.compile("\\{\\{\\s*(\\w+)\\s*\\}\\}").matcher(template);
        StringBuilder sb = new StringBuilder();

        while (matcher.find()) {
            String key = matcher.group(1);
            Object val = variables.get(key);
            String replacement = (val != null) ? Matcher.quoteReplacement(val.toString()) : "";
            matcher.appendReplacement(sb, replacement);
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    /**
     * Helper to extract raw text string from Langfuse Prompt SDK object.
     */
    private String extractRawPromptText(Prompt prompt) {
        if (prompt == null) return null;
        final String[] result = new String[1];

        prompt.visit(new Prompt.Visitor<Void>() {
            @Override
            public Void visitText(TextPrompt textPrompt) {
                result[0] = textPrompt.getPrompt();
                return null;
            }

            @Override
            public Void visitChat(ChatPrompt chatPrompt) {
                StringBuilder sb = new StringBuilder();
                if (chatPrompt.getPrompt() != null) {
                    chatPrompt.getPrompt().forEach(msg -> sb.append(msg.toString()).append("\n"));
                }
                result[0] = sb.toString().trim();
                return null;
            }

            @Override
            public Void _visitUnknown(Object unknownType) {
                result[0] = prompt.toString();
                return null;
            }
        });

        return result[0];
    }

    public void clearCache() {
        cache.clear();
        log.info("[CACHE CLEARED] In-memory prompt cache manually cleared.");
    }

    public boolean isCached(String promptName) {
        CachedPromptEntry entry = cache.get(promptName);
        return entry != null && System.currentTimeMillis() < entry.expireAtEpochMs;
    }

    public void setSimulateOffline(boolean simulateOffline) {
        this.simulateOffline = simulateOffline;
        log.info("[CONFIG UPDATE] Simulate Offline set to: {}", simulateOffline);
    }

    public Map<String, CachedPromptEntry> getCache() {
        return cache;
    }

    // Helper class for TTL cache entry
    public static class CachedPromptEntry {
        public final String rawTemplate;
        public final long expireAtEpochMs;

        public CachedPromptEntry(String rawTemplate, long expireAtEpochMs) {
            this.rawTemplate = rawTemplate;
            this.expireAtEpochMs = expireAtEpochMs;
        }
    }
}
