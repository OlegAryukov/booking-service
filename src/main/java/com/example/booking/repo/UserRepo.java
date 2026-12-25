package com.example.booking.repo;

import com.example.booking.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface UserRepo extends JpaRepository<User, Long> {
    Optional<User> findByPhone(String phone);
    Optional<User> findByCalendarToken(UUID token);
    boolean existsByPhone(String phone);
}
