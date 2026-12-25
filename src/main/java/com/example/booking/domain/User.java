package com.example.booking.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Личность = телефон. Один пользователь на номер; роль — флаг {@code admin}.
 */
@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String phone;

    @Column(nullable = false)
    private String firstName;

    @Column(nullable = false)
    private String lastName;

    private String businessName;

    @Column(nullable = false)
    private boolean admin;

    @Column(nullable = false, unique = true)
    private UUID calendarToken;

    @Column(nullable = false)
    private Instant createdAt;

    protected User() {
    }

    public User(String phone, String firstName, String lastName) {
        this.phone = phone;
        this.firstName = firstName;
        this.lastName = lastName;
        this.admin = false;
        this.calendarToken = UUID.randomUUID();
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getPhone() { return phone; }
    public String getFirstName() { return firstName; }
    public String getLastName() { return lastName; }
    public String getBusinessName() { return businessName; }
    public boolean isAdmin() { return admin; }
    public UUID getCalendarToken() { return calendarToken; }
    public Instant getCreatedAt() { return createdAt; }

    public void setFirstName(String firstName) { this.firstName = firstName; }
    public void setLastName(String lastName) { this.lastName = lastName; }
    public void setBusinessName(String businessName) { this.businessName = businessName; }
    public void setAdmin(boolean admin) { this.admin = admin; }
}
