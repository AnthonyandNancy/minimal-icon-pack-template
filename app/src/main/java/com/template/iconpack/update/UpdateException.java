package com.template.iconpack.update;

public class UpdateException extends Exception {
    private final String code;

    public UpdateException(String code, String message) {
        super(message);
        this.code = code;
    }

    public UpdateException(String code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
