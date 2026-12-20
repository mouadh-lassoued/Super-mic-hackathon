package com.supermariohackathon.email;

public class EmailDeliveryException extends RuntimeException {

    private final boolean retryable;

    public EmailDeliveryException(boolean retryable, String message) {
        super(message);
        this.retryable = retryable;
    }

    public boolean isRetryable() {
        return retryable;
    }
}
