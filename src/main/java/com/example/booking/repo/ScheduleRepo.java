package com.example.booking.repo;

import com.example.booking.domain.Schedule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ScheduleRepo extends JpaRepository<Schedule, Long> {
    Optional<Schedule> findByAdminId(Long adminId);
}
