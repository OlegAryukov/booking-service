package com.example.booking.domain;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * Бронь клиента на слот. {@code activeRef} уникален, пока бронь ACTIVE, и обнуляется при отмене —
 * это и запрет дубля, и способ вернуть место.
 */
@Entity
@Table(name = "booking")
public class Booking {

    public enum Status { ACTIVE, CANCELLED }
    public enum CancelledBy { CLIENT, ADMIN }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long slotId;

    @Column(nullable = false)
    private Long clientId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    /** '<slotId>:<clientId>' пока ACTIVE, null после отмены. */
    @Column(unique = true)
    private String activeRef;

    @Enumerated(EnumType.STRING)
    private CancelledBy cancelledBy;

    private String cancelReason;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant cancelledAt;

    protected Booking() {
    }

    public Booking(Long slotId, Long clientId) {
        this.slotId = slotId;
        this.clientId = clientId;
        this.status = Status.ACTIVE;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public Long getSlotId() { return slotId; }
    public Long getClientId() { return clientId; }
    public Status getStatus() { return status; }
    public String getActiveRef() { return activeRef; }
    public CancelledBy getCancelledBy() { return cancelledBy; }
    public String getCancelReason() { return cancelReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getCancelledAt() { return cancelledAt; }

    public void setActiveRef(String activeRef) { this.activeRef = activeRef; }
}
