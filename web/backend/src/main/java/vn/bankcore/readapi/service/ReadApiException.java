package vn.bankcore.readapi.service;

public class ReadApiException extends RuntimeException {
    private final int status;
    private final String code;
    private final String safeMessage;

    public ReadApiException(int status, String code, String safeMessage) {
        super(safeMessage);
        this.status = status;
        this.code = code;
        this.safeMessage = safeMessage;
    }
    public int status() { return status; }
    public String code() { return code; }
    public String safeMessage() { return safeMessage; }
}
