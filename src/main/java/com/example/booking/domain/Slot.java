package com.example.booking.domain;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * Конкретное занятие: интервал 60 минут конкретного администратора.
 * Инвариант: {@code bookedCount} = число ACTIVE броней слота; 0 &lt;= bookedCount &lt;= capacity.
 */
@Entity
@Table(name = "slot",
        uniqueConstraints = @UniqueConstraint(name = "slot_admin_start", columnNames = {"admin_id", "start_at"}))
public class Slot {

    public enum Status { ACTIVE, CANCELLED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long adminId;

    @Column(nullable = false)
    private Instant startAt;

    @Column(nullable = false)
    private int capacity;

    @Column(nullable = false)
    private int bookedCount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    private Instant cancelledAt;

    private String cancelReason;

    protected Slot() {
    }

    public Slot(Long adminId, Instant startAt, int capacity) {
        this.adminId = adminId;
        this.startAt = startAt;
        this.capacity = capacity;
        this.bookedCount = 0;
        this.status = Status.ACTIVE;
    }

    public Long getId() { return id; }
    public Long getAdminId() { return adminId; }
    public Instant getStartAt() { return startAt; }
    public int getCapacity() { return capacity; }
    public int getBookedCount() { return bookedCount; }
    public Status getStatus() { return status; }
    public Instant getCancelledAt() { return cancelledAt; }
    public String getCancelReason() { return cancelReason; }

    public int getFreeSeats() { return capacity - bookedCount; }
}
