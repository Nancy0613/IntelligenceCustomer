package com.example.aikb.exception;

import lombok.Getter;

@Getter
public enum ErrorCode {

    SUCCESS(0, "success"),
    INVALID_PARAM(4000, "请求参数错误"),
    QUESTION_EMPTY(4001, "用户问题不能为空"),
    KNOWLEDGE_NOT_FOUND(4004, "当前知识库中没有找到相关信息"),
    OPENAI_API_KEY_MISSING(5000, "OpenAI API Key 未配置"),
    OPENAI_CALL_FAILED(5001, "OpenAI 服务调用失败"),
    OPENAI_TIMEOUT(5002, "OpenAI 服务调用超时"),
    NETWORK_ERROR(5003, "网络请求异常"),
    INTERNAL_SERVER_ERROR(5004, "服务端未知异常");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}
