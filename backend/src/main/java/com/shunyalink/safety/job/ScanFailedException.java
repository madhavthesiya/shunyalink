package com.shunyalink.safety.job;

/** A stage couldn't conclude. The code is stored on the job; the message never is (it could contain the URL). */
public class ScanFailedException extends RuntimeException {

    private final String code;

    public ScanFailedException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
