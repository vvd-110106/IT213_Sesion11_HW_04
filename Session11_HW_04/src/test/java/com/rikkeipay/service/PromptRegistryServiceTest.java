package com.rikkeipay.service;

import com.langfuse.client.LangfuseClient;
import com.langfuse.client.resources.prompts.requests.GetPromptRequest;
import com.langfuse.client.resources.prompts.types.Prompt;
import com.langfuse.client.resources.prompts.types.TextPrompt;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class PromptRegistryServiceTest {

    private LangfuseClient langfuseClient;
    private PromptRegistryService promptRegistryService;

    @BeforeEach
    void setUp() {
        langfuseClient = Mockito.mock(LangfuseClient.class, Mockito.RETURNS_DEEP_STUBS);
        promptRegistryService = new PromptRegistryService(langfuseClient);
        ReflectionTestUtils.setField(promptRegistryService, "cacheTtlSeconds", 60L);
        ReflectionTestUtils.setField(promptRegistryService, "promptLabel", "production");
    }

    @Test
    @DisplayName("Tầng 4: Should correctly replace {{variable}} placeholders")
    void testCompileVariables() {
        String template = "Xin chào {{user_name}}, số dư của bạn là {{current_balance}} VNĐ.";
        Map<String, Object> vars = new HashMap<>();
        vars.put("user_name", "Lê Văn C");
        vars.put("current_balance", "10,000,000");

        String result = promptRegistryService.compileVariables(template, vars);

        assertEquals("Xin chào Lê Văn C, số dư của bạn là 10,000,000 VNĐ.", result);
    }

    @Test
    @DisplayName("Tầng 3: Should use DEFAULT_FALLBACK_PROMPT when Langfuse server throws exception")
    void testFallbackWhenServerOffline() {
        when(langfuseClient.prompts().get(eq("banking_transfer_prompt"), any(GetPromptRequest.class)))
                .thenThrow(new RuntimeException("Connection refused: Langfuse server offline"));

        Map<String, Object> vars = new HashMap<>();
        vars.put("user_name", "Nguyễn Văn A");
        vars.put("current_balance", "50,000,000");
        vars.put("bank_policy", "Miễn phí chuyển tiền");

        String prompt = promptRegistryService.getPrompt("banking_transfer_prompt", vars);

        assertNotNull(prompt);
        assertTrue(prompt.contains("Nguyễn Văn A"));
        assertTrue(prompt.contains("50,000,000"));
        assertTrue(prompt.contains("Miễn phí chuyển tiền"));
        assertTrue(prompt.contains("RikkeiPay"));
    }

    @Test
    @DisplayName("Tầng 2: Should hit cache on second invocation and avoid calling Langfuse Client")
    void testCachingBehavior() {
        TextPrompt mockTextPrompt = Mockito.mock(TextPrompt.class);
        when(mockTextPrompt.getPrompt()).thenReturn("System prompt for {{user_name}} from Remote Langfuse.");

        Prompt mockPrompt = Mockito.mock(Prompt.class);
        doAnswer(invocation -> {
            Prompt.Visitor<Void> visitor = invocation.getArgument(0);
            visitor.visitText(mockTextPrompt);
            return null;
        }).when(mockPrompt).visit(any());

        when(langfuseClient.prompts().get(eq("banking_transfer_prompt"), any(GetPromptRequest.class)))
                .thenReturn(mockPrompt);

        Map<String, Object> vars = Map.of("user_name", "Phạm Văn D");

        // First call - Cache Miss (Calls remote SDK)
        String firstCall = promptRegistryService.getPrompt("banking_transfer_prompt", vars);
        assertEquals("System prompt for Phạm Văn D from Remote Langfuse.", firstCall);
        verify(langfuseClient.prompts(), times(1)).get(eq("banking_transfer_prompt"), any(GetPromptRequest.class));

        // Second call - Cache Hit (Does NOT call remote SDK)
        String secondCall = promptRegistryService.getPrompt("banking_transfer_prompt", vars);
        assertEquals("System prompt for Phạm Văn D from Remote Langfuse.", secondCall);
        verify(langfuseClient.prompts(), times(1)).get(eq("banking_transfer_prompt"), any(GetPromptRequest.class));
    }
}
