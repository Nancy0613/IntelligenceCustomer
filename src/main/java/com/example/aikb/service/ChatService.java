package com.example.aikb.service;

import com.example.aikb.client.OpenAiClient;
import com.example.aikb.dto.ApiResponse;
import com.example.aikb.exception.BusinessException;
import com.example.aikb.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatService {

    private static final String PROMPT_TEMPLATE = """
            你是公司内部知识库智能客服，请严格基于下面提供的知识库内容回答用户问题。

            要求：
            1. 只能根据知识库内容回答
            2. 如果知识库中没有相关信息，请回答：“抱歉，当前知识库中没有找到相关信息。”
            3. 回答要简洁、准确、适合公司员工阅读
            4. 不要编造不存在的制度、流程或政策

            知识库内容：
            %s

            用户问题：
            %s
            """;

    private final OpenAiClient openAiClient;
    private final KnowledgeBaseService knowledgeBaseService;

    /**
     * Main SSE entry for the intelligent customer service.
     */
    public void streamChat(String question, SseEmitter emitter) {
        CompletableFuture.runAsync(() -> {
            try {
                validateQuestion(question);
                String knowledge = knowledgeBaseService.searchRelevantContent(question);
                String prompt = buildPrompt(knowledge, question);
                openAiClient.streamChat(prompt, chunk -> sendChunk(emitter, chunk));
                emitter.complete();
            } catch (BusinessException ex) {
                log.warn("Chat streaming business exception: {}", ex.getMessage());
                sendStreamError(emitter, ex.getErrorCode(), ex.getMessage(), ex);
            } catch (Exception ex) {
                log.error("Chat streaming unexpected exception", ex);
                sendStreamError(emitter, ErrorCode.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_SERVER_ERROR.getMessage(), ex);
            }
        });
    }

    /**
     * Reserved synchronous answer capability for future REST APIs.
     */
    public String chat(String question) {
        validateQuestion(question);
        String knowledge = knowledgeBaseService.searchRelevantContent(question);
        return openAiClient.chat(buildPrompt(knowledge, question));
    }

    private void validateQuestion(String question) {
        if (!StringUtils.hasText(question)) {
            throw new BusinessException(ErrorCode.QUESTION_EMPTY);
        }
    }

    private String buildPrompt(String knowledge, String question) {
        return PROMPT_TEMPLATE.formatted(knowledge, question.trim());
    }

    private void sendChunk(SseEmitter emitter, String chunk) {
        try {
            emitter.send(SseEmitter.event().data(chunk));
        } catch (IOException ex) {
            throw new BusinessException(ErrorCode.NETWORK_ERROR, "SSE 数据推送失败");
        }
    }

    private void sendStreamError(SseEmitter emitter, ErrorCode errorCode, String message, Exception ex) {
        try {
            emitter.send(SseEmitter.event()
                    .name("error")
                    .data(ApiResponse.error(errorCode.getCode(), message), MediaType.APPLICATION_JSON));
        } catch (IOException sendEx) {
            log.error("Failed to send SSE error event: {}", sendEx.getMessage());
        } finally {
            emitter.completeWithError(ex);
        }
    }
}
