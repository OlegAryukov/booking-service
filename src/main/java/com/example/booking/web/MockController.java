package com.example.booking.web;

import com.example.booking.domain.MockReceived;
import com.example.booking.domain.WebhookOutbox;
import com.example.booking.repo.MockReceivedRepo;
import com.example.booking.repo.OutboxRepo;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Локальная имитация внешней системы + журнал доставок. */
@RestController
@RequestMapping("/api/mock")
public class MockController {

    private final MockReceivedRepo receivedRepo;
    private final OutboxRepo outboxRepo;
    private final MockState mockState;

    public MockController(MockReceivedRepo receivedRepo, OutboxRepo outboxRepo, MockState mockState) {
        this.receivedRepo = receivedRepo;
        this.outboxRepo = outboxRepo;
        this.mockState = mockState;
    }

    @PostMapping("/webhook")
    public ResponseEntity<Void> receive(@RequestHeader(value = "X-Event-Id", required = false) String eventId,
                                        @RequestBody String body) {
        UUID id = eventId == null ? null : safeUuid(eventId);
        receivedRepo.save(new MockReceived(id, null, body));
        return switch (mockState.getMode()) {
            case "fail" -> ResponseEntity.status(500).build();
            case "timeout" -> {
                try {
                    Thread.sleep(5000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                yield ResponseEntity.ok().build();
            }
            default -> ResponseEntity.ok().build();
        };
    }

    @PostMapping("/config")
    public Map<String, String> config(@RequestBody Dtos.MockConfigRequest req) {
        mockState.setMode(req.mode());
        return Map.of("mode", mockState.getMode());
    }

    @GetMapping("/inbox")
    public List<Map<String, Object>> inbox() {
        return receivedRepo.findTop50ByOrderByReceivedAtDesc().stream()
                .map(m -> Map.<String, Object>of(
                        "eventId", m.getEventId() == null ? "" : m.getEventId().toString(),
                        "payload", m.getPayload(),
                        "receivedAt", m.getReceivedAt().toString()))
                .toList();
    }

    @GetMapping("/outbox")
    public List<Map<String, Object>> outbox() {
        return outboxRepo.findAll(Sort.by(Sort.Direction.DESC, "id")).stream()
                .limit(100)
                .map(e -> Map.<String, Object>of(
                        "eventType", e.getEventType(),
                        "status", e.getStatus().name(),
                        "attempts", e.getAttempts(),
                        "lastError", e.getLastError() == null ? "" : e.getLastError(),
                        "createdAt", e.getCreatedAt().toString()))
                .toList();
    }

    private UUID safeUuid(String s) {
        try {
            return UUID.fromString(s);
        } catch (Exception e) {
            return null;
        }
    }
}
