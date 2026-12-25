package com.example.booking.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/** Входящее сообщение локальной имитации внешней системы. */
@Entity
@Table(name = "mock_received")
public class MockReceived {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private UUID eventId;

    private String eventType;

    @Lob
    private String payload;

    @Column(nullable = false)
    private Instant receivedAt;

    protected MockReceived() {
    }

    public MockReceived(UUID eventId, String eventType, String payload) {
        this.eventId = eventId;
        this.eventType = eventType;
        this.payload = payload;
        this.receivedAt = Instant.now();
    }

    public Long getId() { return id; }
    public UUID getEventId() { return eventId; }
    public String getEventType() { return eventType; }
    public String getPayload() { return payload; }
    public Instant getReceivedAt() { return receivedAt; }
}
