package vn.bankcore.readapi.repository;

public class ReadSourceUnavailableException extends RuntimeException {
    public ReadSourceUnavailableException() {
        super("No approved row-scoped Oracle read source is configured.");
    }
}
