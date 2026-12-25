package com.example.booking.service;

import com.example.booking.domain.PhoneCode;
import com.example.booking.domain.User;
import com.example.booking.repo.PhoneCodeRepo;
import com.example.booking.repo.UserRepo;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Аутентификация по телефону. В тестовом режиме код всегда "0000", но сам факт выдачи
 * кода проверяется (verify без request-code не пройдёт). Тикет регистрации выдаётся всегда.
 */
@Service
public class AuthService {

    static final String TEST_CODE = "0000";
    static final Duration CODE_TTL = Duration.ofMinutes(5);
    static final Duration TICKET_TTL = Duration.ofMinutes(10);

    private final PhoneCodeRepo codeRepo;
    private final UserRepo userRepo;

    public AuthService(PhoneCodeRepo codeRepo, UserRepo userRepo) {
        this.codeRepo = codeRepo;
        this.userRepo = userRepo;
    }

    public void requestCode(String rawPhone) {
        String phone = Phone.normalize(rawPhone);
        codeRepo.save(new PhoneCode(phone, TEST_CODE, Instant.now().plus(CODE_TTL)));
    }

    public record VerifyResult(User user, boolean needsRegistration, UUID ticket) {}

    @Transactional
    public VerifyResult verify(String rawPhone, String code) {
        String phone = Phone.normalize(rawPhone);
        PhoneCode row = findActiveCode(phone, code);
        row.setUsed(true);
        row.setTicket(UUID.randomUUID());
        row.setTicketExpiresAt(Instant.now().plus(TICKET_TTL));
        codeRepo.save(row);

        User user = userRepo.findByPhone(phone).orElse(null);
        return new VerifyResult(user, user == null, row.getTicket());
    }

    @Transactional
    public void consumeCode(String rawPhone, String code) {
        String phone = Phone.normalize(rawPhone);
        PhoneCode row = findActiveCode(phone, code);
        row.setUsed(true);
        codeRepo.save(row);
    }

    @Transactional
    public User registerAdmin(String firstName, String lastName, String businessName, UUID ticket) {
        if (firstName == null || firstName.isBlank() || lastName == null || lastName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Имя и фамилия обязательны");
        }
        PhoneCode row = codeRepo.findByTicketAndTicketExpiresAtAfter(ticket, Instant.now())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Тикет регистрации недействителен"));

        User user = userRepo.findByPhone(row.getPhone())
                .orElseGet(() -> new User(row.getPhone(), firstName, lastName));
        user.setFirstName(firstName);
        user.setLastName(lastName);
        if (businessName != null && !businessName.isBlank()) {
            user.setBusinessName(businessName.trim());
        }
        user.setAdmin(true);
        return userRepo.save(user);
    }

    private PhoneCode findActiveCode(String phone, String code) {
        return codeRepo.findFirstByPhoneAndCodeAndUsedFalseAndExpiresAtAfterOrderByCreatedAtDesc(
                        phone, code, Instant.now())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Неверный или просроченный код"));
    }
}
