package com.gregisoft.explorer.tour.photo;

public class PhotoProcessingException extends RuntimeException {
    public enum Reason { INVALID_IMAGE, LIMIT, BUSY, UNAVAILABLE, TIMEOUT, STORAGE }
    private final Reason reason;

    public PhotoProcessingException(String message) {
        this(Reason.INVALID_IMAGE, message, null);
    }

    public PhotoProcessingException(String message, Throwable cause) {
        this(Reason.INVALID_IMAGE, message, cause);
    }

    public PhotoProcessingException(Reason reason, String message) {
        this(reason, message, null);
    }

    public PhotoProcessingException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
