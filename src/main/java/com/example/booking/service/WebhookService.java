package com.example.booking.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.*;
import java.time.*;
import java.util.UUID;

@Service
public class WebhookService {
    private final JdbcClient db;
    private final URI endpoint;
    private final boolean enabled;
    private final HttpClient http =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    public WebhookService(
            JdbcClient db,
            @Value("${app.webhook-url}") URI endpoint,
            @Value("${app.delivery-enabled:true}") boolean enabled) {
        this.db = db;
        this.endpoint = endpoint;
        this.enabled = enabled;
    }

    record Pending(UUID id, String payload, UUID integrationKey, int attempts) {}

    @Scheduled(fixedDelay = 2000)
    public void sendPending() {
        if (enabled) deliverBatch();
    }

    public void deliverBatch() {
        var ids =
                db.sql(
                                """
                                select id from delivery where status='PENDING' and next_at<=current_timestamp
                                order by next_at,id fetch first 50 rows only
                                """)
                        .query(UUID.class)
                        .list();
        for (UUID id : ids) {
            UUID lease = UUID.randomUUID();
            if (db.sql(
                                    """
                                    update delivery set lease=?,next_at=? where id=? and status='PENDING' and next_at<=current_timestamp
                                    """)
                            .params(lease, OffsetDateTime.now().plusSeconds(30), id)
                            .update()
                    != 1) continue;
            var e =
                    db.sql(
                                    """
                                    select d.id,d.payload,b.integration_key,d.attempts from delivery d
                                    join business b on d.business_id=b.id where d.id=?
                                    """)
                            .param(id)
                            .query(Pending.class)
                            .single();
            String error;
            try {
                var request =
                        HttpRequest.newBuilder(endpoint)
                                .timeout(Duration.ofSeconds(3))
                                .header("Content-Type", "application/json")
                                .header("X-Event-Id", id.toString())
                                .header("X-Integration-Key", e.integrationKey().toString())
                                .POST(HttpRequest.BodyPublishers.ofString(e.payload()))
                                .build();
                int status =
                        http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
                error = status >= 200 && status < 300 ? null : "HTTP " + status;
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return; // Другой воркер подберёт событие после истечения аренды.
            } catch (java.io.IOException ex) {
                error = ex.getClass().getSimpleName();
            }
            int attempts = e.attempts() + 1;
            String state = error == null ? "SENT" : attempts >= 5 ? "FAILED" : "PENDING";
            db.sql(
                            """
                            update delivery set status=:state,attempts=:attempts,last_error=:error,next_at=:next,lease=null
                            where id=:id and lease=:lease
                            """)
                    .param("state", state)
                    .param("attempts", attempts)
                    .param("error", error, java.sql.Types.VARCHAR)
                    .param("next", OffsetDateTime.now().plusSeconds(1L << attempts))
                    .param("id", id)
                    .param("lease", lease)
                    .update();
        }
    }
}
