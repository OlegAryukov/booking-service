package com.example.booking.repo;

import com.example.booking.domain.WebhookOutbox;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface OutboxRepo extends JpaRepository<WebhookOutbox, Long> {
    List<WebhookOutbox> findTop100ByStatusAndNextAttemptAtBeforeOrderByNextAttemptAtAsc(
            WebhookOutbox.Status status, Instant now);
}
