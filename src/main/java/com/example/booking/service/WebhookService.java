package com.example.booking.service;

import com.example.booking.config.AppProperties;
import com.example.booking.domain.WebhookOutbox;
import com.example.booking.repo.OutboxRepo;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Доставка событий во внешнюю систему по паттерну outbox:
 * событие пишется в транзакции бизнес-операции, отправка — шедулером после коммита,
 * с экспоненциальным бэкоффом и ограниченным числом попыток. At-least-once, идемпотентность
 * на стороне получателя по заголовку X-Event-Id.
 */
@Service
public class WebhookService {

    private static final int MAX_ATTEMPTS = 5;

    private final OutboxRepo outboxRepo;
    private final AppProperties props;
    private final ObjectMapper mapper;

    public WebhookService(OutboxRepo outboxRepo, AppProperties props, ObjectMapper mapper) {
        this.outboxRepo = outboxRepo;
        this.props = props;
        this.mapper = mapper;
    }

    public void enqueue(String eventType, Object payload) {
        try {
            outboxRepo.save(new WebhookOutbox(UUID.randomUUID(), eventType, mapper.writeValueAsString(payload)));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Не удалось сериализовать событие", e);
        }
    }

    @Scheduled(fixedDelay = 5000)
    @Transactional
    public void sendPending() {
        List<WebhookOutbox> batch = outboxRepo
                .findTop100ByStatusAndNextAttemptAtBeforeOrderByNextAttemptAtAsc(
                        WebhookOutbox.Status.PENDING, Instant.now());
        if (batch.isEmpty()) {
            return;
        }
        RestClient client = RestClient.builder().build();
        for (WebhookOutbox e : batch) {
            boolean ok;
            try {
                ok = Boolean.TRUE.equals(client.post()
                        .uri(props.webhookUrl())
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .header("X-Event-Id", e.getEventId().toString())
                        .body(e.getPayload())
                        .exchange((req, res) -> res.getStatusCode().is2xxSuccessful()));
            } catch (Exception ex) {
                ok = false;
                fail(e, ex.getMessage());
            }
            if (ok) {
                e.setStatus(WebhookOutbox.Status.SENT);
                e.setLastError(null);
            }
            outboxRepo.save(e);
        }
    }

    private void fail(WebhookOutbox e, String error) {
        int attempts = e.getAttempts() + 1;
        e.setAttempts(attempts);
        e.setLastError(error == null ? "HTTP error" : truncate(error));
        if (attempts >= MAX_ATTEMPTS) {
            e.setStatus(WebhookOutbox.Status.FAILED);
        } else {
            long seconds = Math.min(64, 1L << Math.min(attempts, 6));
            e.setNextAttemptAt(Instant.now().plusSeconds(seconds));
        }
    }

    private String truncate(String s) {
        return s.length() > 500 ? s.substring(0, 500) : s;
    }
}
