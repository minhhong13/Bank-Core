package vn.bankcore.readapi.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.http.HttpStatus;
import vn.bankcore.readapi.service.ReadApiException;

class ApiExceptionHandlerTest {
    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    @Test
    void preservesSafeContractErrorCodeAndStatus() {
        var response = handler.readApi(new ReadApiException(409, "REFERENCE_CONFLICT", "Mã tham chiếu đã được dùng."));
        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals(new ApiError("REFERENCE_CONFLICT", "Mã tham chiếu đã được dùng."), response.getBody());
    }

    @Test
    void readSourceUnavailableIsSafe503() {
        var response = handler.sourceUnavailable();
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertEquals("SERVICE_UNAVAILABLE", response.getBody().code());
    }

    @Test
    void unexpectedFailureDoesNotExposeSqlOrTriggerText() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/accounts");
        var response = handler.unexpected(new RuntimeException("ORA-20024 trigger SQL and row content"), request);
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertEquals("INTERNAL_ERROR", response.getBody().code());
        assertFalse(response.getBody().message().contains("ORA-"));
        assertFalse(response.getBody().message().contains("trigger"));
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void unexpectedFailureDoesNotLogPathValuesOrExceptionText(CapturedOutput output) {
        var request = new MockHttpServletRequest("GET", "/api/v1/accounts/PRIVATE_PATH_VALUE");
        request.setAttribute(org.springframework.web.servlet.HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/api/v1/accounts/{id}");
        handler.unexpected(new RuntimeException("PRIVATE_EXCEPTION_VALUE"), request);
        assertFalse(output.getAll().contains("PRIVATE_PATH_VALUE"));
        assertFalse(output.getAll().contains("PRIVATE_EXCEPTION_VALUE"));
    }
}
