package com.example.aikb.exception;

public class OpenAiException extends BusinessException {

    public OpenAiException(ErrorCode errorCode) {
        super(errorCode);
    }

    public OpenAiException(ErrorCode errorCode, String message) {
        super(errorCode, message);
    }
}
