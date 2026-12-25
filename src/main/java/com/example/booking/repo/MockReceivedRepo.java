package com.example.booking.repo;

import com.example.booking.domain.MockReceived;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MockReceivedRepo extends JpaRepository<MockReceived, Long> {
    List<MockReceived> findTop50ByOrderByReceivedAtDesc();
}
