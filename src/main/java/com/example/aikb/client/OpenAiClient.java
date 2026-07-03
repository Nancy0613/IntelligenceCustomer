package com.example.aikb.client;

import com.example.aikb.config.OpenAiProperties;
import com.example.aikb.exception.ErrorCode;
import com.example.aikb.exception.OpenAiException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.function.Consumer;

@Slf4j
@Component
public class OpenAiClient {

    private static final String CHAT_COMPLETIONS_PATH = "/v1/chat/completions";

    private final OpenAiProperties openAiProperties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public OpenAiClient(OpenAiProperties openAiProperties, ObjectMapper objectMapper) {
        this.openAiProperties = openAiProperties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(openAiProperties.getConnectTimeoutSeconds()))
                .build();
    }

    /**
     * Standard non-streaming chat completion for future extension.
     */
    public String chat(String prompt) {
        validateProperties();
        HttpRequest request = buildRequest(buildRequestBody(prompt, false));

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            ensureSuccess(response.statusCode(), response.body());
            JsonNode root = objectMapper.readTree(response.body());
            String content = root.path("choices").path(0).path("message").path("content").asText();
            if (!StringUtils.hasText(content)) {
                throw new OpenAiException(ErrorCode.OPENAI_CALL_FAILED, "OpenAI 返回内容为空");
            }
            return content;
        } catch (OpenAiException ex) {
            throw ex;
        } catch (JsonProcessingException ex) {
            throw new OpenAiException(ErrorCode.OPENAI_CALL_FAILED, "解析 OpenAI 响应失败");
        } catch (java.net.http.HttpTimeoutException ex) {
            throw new OpenAiException(ErrorCode.OPENAI_TIMEOUT);
        } catch (IOException ex) {
            log.error("OpenAI request I/O exception: {}", ex.getMessage());
            throw new OpenAiException(ErrorCode.NETWORK_ERROR, "调用 OpenAI 时发生网络异常");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new OpenAiException(ErrorCode.OPENAI_CALL_FAILED, "调用 OpenAI 被中断");
        }
    }

    /**
     * Stream chat completion content token by token.
     */
    public void streamChat(String prompt, Consumer<String> chunkConsumer) {
        validateProperties();
        HttpRequest request = buildRequest(buildRequestBody(prompt, true));

        try {
            HttpResponse<java.io.InputStream> response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                String responseBody = new String(response.body().readAllBytes(), StandardCharsets.UTF_8);
                ensureSuccess(response.statusCode(), responseBody);
            }

            try (BufferedReader reader = new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (!StringUtils.hasText(line) || !line.startsWith("data:")) {
                        continue;
                    }

                    String data = line.substring(5).trim();
                    if ("[DONE]".equals(data)) {
                        return;
                    }

                    JsonNode root = objectMapper.readTree(data);
                    JsonNode choices = root.path("choices");
                    if (!choices.isArray() || choices.isEmpty()) {
                        continue;
                    }

                    JsonNode choice = choices.get(0);
                    String content = choice.path("delta").path("content").asText("");
                    if (StringUtils.hasText(content)) {
                        chunkConsumer.accept(content);
                    }

                    String finishReason = choice.path("finish_reason").asText();
                    if (StringUtils.hasText(finishReason) && !"null".equalsIgnoreCase(finishReason)) {
                        return;
                    }
                }
            }
        } catch (OpenAiException ex) {
            throw ex;
        } catch (JsonProcessingException ex) {
            throw new OpenAiException(ErrorCode.OPENAI_CALL_FAILED, "解析 OpenAI 流式响应失败");
        } catch (java.net.http.HttpTimeoutException ex) {
            throw new OpenAiException(ErrorCode.OPENAI_TIMEOUT);
        } catch (IOException ex) {
            log.error("OpenAI streaming I/O exception: {}", ex.getMessage());
            throw new OpenAiException(ErrorCode.NETWORK_ERROR, "调用 OpenAI 时发生网络异常");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new OpenAiException(ErrorCode.OPENAI_CALL_FAILED, "调用 OpenAI 被中断");
        }
    }

    private HttpRequest buildRequest(String requestBody) {
        return HttpRequest.newBuilder()
                .uri(URI.create(trimTrailingSlash(openAiProperties.getBaseUrl()) + CHAT_COMPLETIONS_PATH))
                .timeout(Duration.ofSeconds(openAiProperties.getReadTimeoutSeconds()))
                .header("Authorization", "Bearer " + openAiProperties.getApiKey())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8))
                .build();
    }

    private String buildRequestBody(String prompt, boolean stream) {
        ObjectNode requestBody = objectMapper.createObjectNode();
        requestBody.put("model", openAiProperties.getModel());
        requestBody.put("stream", stream);
        requestBody.put("temperature", openAiProperties.getTemperature());

        ArrayNode messages = requestBody.putArray("messages");
        messages.add(createMessage("system", "你是公司内部知识库智能客服，请严格基于知识库内容回答，不要编造任何制度、流程或政策。"));
        messages.add(createMessage("user", prompt));
        return requestBody.toString();
    }

    private ObjectNode createMessage(String role, String content) {
        ObjectNode message = objectMapper.createObjectNode();
        message.put("role", role);
        message.put("content", content);
        return message;
    }

    private void ensureSuccess(int statusCode, String responseBody) {
        if (statusCode >= 200 && statusCode < 300) {
            return;
        }
        String errorMessage = extractErrorMessage(responseBody);
        log.error("OpenAI request failed, status={}, message={}", statusCode, errorMessage);
        throw new OpenAiException(ErrorCode.OPENAI_CALL_FAILED, errorMessage);
    }

    private String extractErrorMessage(String responseBody) {
        if (!StringUtils.hasText(responseBody)) {
            return ErrorCode.OPENAI_CALL_FAILED.getMessage();
        }
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            String message = root.path("error").path("message").asText();
            return StringUtils.hasText(message) ? message : ErrorCode.OPENAI_CALL_FAILED.getMessage();
        } catch (JsonProcessingException ex) {
            return responseBody;
        }
    }

    private void validateProperties() {
        if (!StringUtils.hasText(openAiProperties.getApiKey())) {
            throw new OpenAiException(ErrorCode.OPENAI_API_KEY_MISSING);
        }
        if (!StringUtils.hasText(openAiProperties.getBaseUrl())) {
            throw new OpenAiException(ErrorCode.OPENAI_CALL_FAILED, "OpenAI base-url 未配置");
        }
        if (!StringUtils.hasText(openAiProperties.getModel())) {
            throw new OpenAiException(ErrorCode.OPENAI_CALL_FAILED, "OpenAI model 未配置");
        }
    }

    private String trimTrailingSlash(String baseUrl) {
        if (baseUrl.endsWith("/")) {
            return baseUrl.substring(0, baseUrl.length() - 1);
        }
        return baseUrl;
    }
}
