package com.jaeychoi.omnime.infrastructure.ai;

final class RetryableAiException extends RuntimeException {
    RetryableAiException(String message, Throwable cause) {
        super(message, cause);
    }
}
