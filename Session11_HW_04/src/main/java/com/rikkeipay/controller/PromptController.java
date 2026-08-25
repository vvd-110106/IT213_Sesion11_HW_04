package com.rikkeipay.controller;

import com.rikkeipay.service.PromptRegistryService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/prompts")
public class PromptController {

    private final PromptRegistryService promptRegistryService;

    public PromptController(PromptRegistryService promptRegistryService) {
        this.promptRegistryService = promptRegistryService;
    }

    @GetMapping("/transfer")
    public ResponseEntity<Map<String, Object>> getBankingTransferPrompt(
            @RequestParam(defaultValue = "banking_transfer_prompt") String promptName,
            @RequestParam(defaultValue = "Nguyễn Văn A") String userName,
            @RequestParam(defaultValue = "50,000,000") String balance,
            @RequestParam(defaultValue = "Miễn phí chuyển tiền nội bộ, Hạn mức 500.000.000 VNĐ/ngày") String policy
    ) {
        Map<String, Object> variables = new HashMap<>();
        variables.put("user_name", userName);
        variables.put("current_balance", balance);
        variables.put("bank_policy", policy);

        boolean wasCachedBefore = promptRegistryService.isCached(promptName);
        long startTime = System.nanoTime();

        String promptText = promptRegistryService.getPrompt(promptName, variables);

        long executionLatencyMs = (System.nanoTime() - startTime) / 1_000_000;

        Map<String, Object> response = new HashMap<>();
        response.put("promptName", promptName);
        response.put("wasCached", wasCachedBefore);
        response.put("executionLatencyMs", executionLatencyMs);
        response.put("compiledPrompt", promptText);
        response.put("timestamp", LocalDateTime.now().toString());

        return ResponseEntity.ok(response);
    }

    @PostMapping("/cache/clear")
    public ResponseEntity<Map<String, String>> clearCache() {
        promptRegistryService.clearCache();
        Map<String, String> response = new HashMap<>();
        response.put("message", "In-memory cache cleared successfully.");
        return ResponseEntity.ok(response);
    }

    @PostMapping("/simulate-offline")
    public ResponseEntity<Map<String, Object>> setSimulateOffline(@RequestParam boolean offline) {
        promptRegistryService.setSimulateOffline(offline);
        Map<String, Object> response = new HashMap<>();
        response.put("simulateOffline", offline);
        response.put("message", offline ? "Offline simulation activated (Fallback active)." : "Offline simulation deactivated.");
        return ResponseEntity.ok(response);
    }
}
