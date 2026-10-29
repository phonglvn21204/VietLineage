package com.company.project.module.restoration.exception;

public class RestorationProviderException extends RuntimeException {
    private final boolean definitive;
    private final String code;
    public RestorationProviderException(String code, boolean definitive) {
        super(code);
        this.code = code;
        this.definitive = definitive;
    }
    public boolean definitive() {
        return definitive;
    }
    public String code() {
        return code;
    }
}
