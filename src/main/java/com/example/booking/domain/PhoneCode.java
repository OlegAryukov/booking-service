package com.example.booking.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Запись о выданном коде подтверждения телефона. В тестовом режиме код всегда "0000".
 * {@code ticket} — короткоживущий токен регистрации, выдаётся после успешного подтверждения.
 */
@Entity
@Table(name = "phone_codes")
public class PhoneCode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String phone;

    @Column(nullable = false)
    private String code;

    @Column(nullable = false)
    private Instant expiresAt;

    @Column(nullable = false)
    private boolean used;

    @Column(unique = true)
    private UUID ticket;

    private Instant ticketExpiresAt;

    @Column(nullable = false)
    private Instant createdAt;

    protected PhoneCode() {
    }

    public PhoneCode(String phone, String code, Instant expiresAt) {
        this.phone = phone;
        this.code = code;
        this.expiresAt = expiresAt;
        this.used = false;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getPhone() { return phone; }
    public String getCode() { return code; }
    public Instant getExpiresAt() { return expiresAt; }
    public boolean isUsed() { return used; }
    public UUID getTicket() { return ticket; }
    public Instant getTicketExpiresAt() { return ticketExpiresAt; }
    public Instant getCreatedAt() { return createdAt; }

    public void setUsed(boolean used) { this.used = used; }
    public void setTicket(UUID ticket) { this.ticket = ticket; }
    public void setTicketExpiresAt(Instant ticketExpiresAt) { this.ticketExpiresAt = ticketExpiresAt; }
}
