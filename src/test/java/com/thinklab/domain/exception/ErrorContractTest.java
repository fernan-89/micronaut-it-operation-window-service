package com.thinklab.domain.exception;

import com.thinklab.domain.service.WindowCollisionChecker.WindowConflict;
import com.thinklab.infrastructure.adapter.in.web.handler.ConflictsProblemExtension;
import com.thinklab.kit.web.GlobalExceptionHandler;
import io.micronaut.http.HttpHeaders;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ErrorContractTest {

    private GlobalExceptionHandler exceptionHandler;
    private HttpRequest<?> request;
    private HttpHeaders headers;

    @BeforeEach
    void setUp() {
        exceptionHandler = new GlobalExceptionHandler(List.of(new ConflictsProblemExtension()));
        request = Mockito.mock(HttpRequest.class);
        headers = Mockito.mock(HttpHeaders.class);
        Mockito.when(request.getPath()).thenReturn("/it-operation-window/v1/test");
        Mockito.when(request.getAttribute(Mockito.eq("traceId"), Mockito.eq(String.class))).thenReturn(Optional.empty());
        Mockito.when(request.getHeaders()).thenReturn(headers);
        Mockito.when(headers.get("X-Trace-Id")).thenReturn(null);
    }

    private Map<String, Object> assertProblem(HttpResponse<Map<String, Object>> response, HttpStatus status, String code) {
        assertNotNull(response);
        assertEquals(status, response.getStatus());
        Map<String, Object> body = response.body();
        assertNotNull(body);
        assertEquals(status.getCode(), body.get("status"));
        assertEquals(code, body.get("error_code"));
        assertEquals("/it-operation-window/v1/test", body.get("instance"));
        assertNotNull(body.get("timestamp"));
        assertNotNull(body.get("title"));
        assertNotNull(body.get("type"));
        return body;
    }

    @Test
    @DisplayName("MaintenanceTicketNotFoundException maps to 404 with ERR-OPS-00404")
    void ticketNotFound() {
        assertProblem(exceptionHandler.handle(request, new MaintenanceTicketNotFoundException(UUID.randomUUID())),
                HttpStatus.NOT_FOUND, "ERR-OPS-00404");
    }

    @Test
    @DisplayName("InvalidTicketStatusException maps to 409 with ERR-OPS-00409")
    void ticketConflict() {
        assertProblem(exceptionHandler.handle(request, new InvalidTicketStatusException("illegal")), HttpStatus.CONFLICT, "ERR-OPS-00409");
    }

    @Test
    @DisplayName("FreezeOverrideNotPermittedException maps to 403 with ERR-WIN-00403 and names the role")
    void freezeOverrideNotPermitted() {
        Map<String, Object> body = assertProblem(exceptionHandler.handle(request, new com.thinklab.domain.exception.FreezeOverrideNotPermittedException("OPERATOR")),
                HttpStatus.FORBIDDEN, "ERR-WIN-00403");

        assertTrue(body.get("detail").toString().contains("OPERATOR"));
    }

    @Test
    @DisplayName("WindowNotFoundException maps to 404 with ERR-WIN-00404")
    void windowNotFound() {
        UUID id = UUID.randomUUID();

        Map<String, Object> body = assertProblem(exceptionHandler.handle(request, new WindowNotFoundException(id)),
                HttpStatus.NOT_FOUND, "ERR-WIN-00404");

        assertTrue(body.get("detail").toString().contains(id.toString()));
        assertEquals("https://api.thinklab.com/errors/err-win-00404", body.get("type"));
    }

    @Test
    @DisplayName("InvalidWindowStatusException maps to 409 with ERR-WIN-00409")
    void windowConflict() {
        assertProblem(exceptionHandler.handle(request, new InvalidWindowStatusException("illegal")), HttpStatus.CONFLICT, "ERR-WIN-00409");
    }

    @Test
    @DisplayName("WindowCollisionException maps to 409 with ERR-COL-00409 and exposes the impact as `conflicts`")
    @SuppressWarnings("unchecked")
    void collisionExposesImpact() {
        UUID windowId = UUID.randomUUID();
        UUID asset = UUID.randomUUID();
        Instant start = Instant.parse("2026-10-01T10:00:00Z");
        Instant end = Instant.parse("2026-10-01T12:00:00Z");

        Map<String, Object> body = assertProblem(exceptionHandler.handle(request,
                        new WindowCollisionException(List.of(new WindowConflict(windowId, "Firmware", start, end, Set.of(asset))))),
                HttpStatus.CONFLICT, "ERR-COL-00409");

        List<Map<String, Object>> conflicts = (List<Map<String, Object>>) body.get("conflicts");
        assertEquals(1, conflicts.size());
        assertEquals(windowId.toString(), conflicts.get(0).get("windowId"));
        assertEquals("Firmware", conflicts.get(0).get("title"));
        assertEquals("2026-10-01T10:00:00Z", conflicts.get(0).get("startAt"));
        assertEquals("2026-10-01T12:00:00Z", conflicts.get(0).get("endAt"));
        assertEquals(List.of(asset.toString()), conflicts.get(0).get("overlappingAssetIds"));
    }

    @Test
    @DisplayName("non-collision business errors carry no `conflicts` member")
    void noConflictsMemberForOtherErrors() {
        Map<String, Object> body = assertProblem(exceptionHandler.handle(request, new InvalidWindowStatusException("x")),
                HttpStatus.CONFLICT, "ERR-WIN-00409");

        assertFalse(body.containsKey("conflicts"));
    }

    @Test
    @DisplayName("WindowNotFoundException also accepts a message of its own")
    void withItsOwnMessage() {
        assertProblem(exceptionHandler.handle(request, new WindowNotFoundException("x")), HttpStatus.NOT_FOUND, "ERR-WIN-00404");
    }
}
