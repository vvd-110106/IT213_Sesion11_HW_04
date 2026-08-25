package com.rikkeipay.runner;

import com.rikkeipay.service.PromptRegistryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * CommandLineRunner demonstrating both Online Cache-Hit scenario
 * and Offline Defensive Fallback scenario.
 */
@Component
public class DemoRunner implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoRunner.class);

    private final PromptRegistryService promptRegistryService;

    public DemoRunner(PromptRegistryService promptRegistryService) {
        this.promptRegistryService = promptRegistryService;
    }

    @Override
    public void run(String... args) throws Exception {
        log.info("==================================================================================");
        log.info("   DEMO: RIKKEIPAY PROMPT REGISTRY (LANGFUSE CACHING & DEFENSIVE FALLBACK)        ");
        log.info("==================================================================================");

        String promptName = "banking_transfer_prompt";
        Map<String, Object> variables = new HashMap<>();
        variables.put("user_name", "Trần Thị B");
        variables.put("current_balance", "120,500,000");
        variables.put("bank_policy", "Miễn phí chuyển tiền 24/7, xác thực OTP cho giao dịch > 10 triệu");

        // ----------------------------------------------------------------------------------
        // SCENARIO 1: LANGFUSE ONLINE & IN-MEMORY CACHING (0ms Latency)
        // ----------------------------------------------------------------------------------
        log.info("\n--- [SCENARIO 1: LANGFUSE ONLINE & IN-MEMORY CACHING DEMO] ---");
        
        // Step 1: Initial call (Remote Fetch or Fallback Cache Init)
        log.info(">>> [Call 1] Requesting prompt '{}' for the first time...", promptName);
        long start1 = System.nanoTime();
        String result1 = promptRegistryService.getPrompt(promptName, variables);
        long latency1 = (System.nanoTime() - start1) / 1_000_000;
        log.info(">>> [Call 1 Result] Latency: {} ms | Compiled Prompt:\n{}", latency1, result1);

        // Step 2: Immediate second call (In-Memory Cache Hit)
        log.info("\n>>> [Call 2] Requesting prompt '{}' a second time (Checking Cache)...", promptName);
        long start2 = System.nanoTime();
        String result2 = promptRegistryService.getPrompt(promptName, variables);
        long latency2 = (System.nanoTime() - start2) / 1_000_000;
        log.info(">>> [Call 2 Result] Latency: {} ms (0ms Cache Hit!) | Compiled Prompt:\n{}", latency2, result2);

        // ----------------------------------------------------------------------------------
        // SCENARIO 2: LANGFUSE OFFLINE & DEFENSIVE FALLBACK
        // ----------------------------------------------------------------------------------
        log.info("\n--- [SCENARIO 2: LANGFUSE OFFLINE & DEFENSIVE FALLBACK DEMO] ---");
        log.info(">>> Simulating Langfuse Server Offline (Docker container down / network error)...");
        
        promptRegistryService.clearCache();
        promptRegistryService.setSimulateOffline(true);

        log.info(">>> [Call 3] Requesting prompt '{}' when Langfuse Server is offline...", promptName);
        long start3 = System.nanoTime();
        String result3 = promptRegistryService.getPrompt(promptName, variables);
        long latency3 = (System.nanoTime() - start3) / 1_000_000;
        log.info(">>> [Call 3 Result] Latency: {} ms | Fallback Prompt Rendered:\n{}", latency3, result3);

        // Reset simulation mode
        promptRegistryService.setSimulateOffline(false);
        log.info("\n==================================================================================");
        log.info("   DEMO COMPLETED SUCCESSFULLY: APPLICATION STABLE WITHOUT CRASHING                ");
        log.info("==================================================================================");
    }
}
