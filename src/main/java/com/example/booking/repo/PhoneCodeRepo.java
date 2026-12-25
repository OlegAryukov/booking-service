package com.example.booking.repo;

import com.example.booking.domain.PhoneCode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface PhoneCodeRepo extends JpaRepository<PhoneCode, Long> {
    Optional<PhoneCode> findFirstByPhoneAndCodeAndUsedFalseAndExpiresAtAfterOrderByCreatedAtDesc(
            String phone, String code, Instant now);

    Optional<PhoneCode> findByTicketAndTicketExpiresAtAfter(UUID ticket, Instant now);
}
