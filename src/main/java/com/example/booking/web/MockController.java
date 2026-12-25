package com.example.booking.web;

import com.example.booking.domain.Rental.*;
import com.example.booking.service.*;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@RestController
public class MockController {
    private final StudioService studios;
    private final BookingService bookings;
    private final JdbcClient db;

    public MockController(StudioService studios, BookingService bookings, JdbcClient db) {
        this.studios = studios;
        this.bookings = bookings;
        this.db = db;
    }

    @PostMapping("/api/integrations/events")
    public Booking event(
            @RequestHeader("X-Integration-Key") UUID key,
            @RequestHeader("X-Event-Id") UUID id,
            @Valid @RequestBody Incoming form) {
        return bookings.incoming(key, id, form);
    }

    @PostMapping("/api/mock/webhook")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void receive(
            @RequestHeader("X-Integration-Key") UUID key,
            @RequestHeader("X-Event-Id") UUID id,
            @RequestBody Event e) {
        UUID tenant = bookings.integrationBusiness(key);
        if (!tenant.equals(e.businessId()) || !id.equals(e.eventId()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if ("fail"
                .equals(
                        db.sql("select mock_mode from business where id=?")
                                .param(tenant)
                                .query(String.class)
                                .single()))
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Тестовая ошибка");
        // Первичный ключ сохраняет одну квитанцию при повторной доставке.
        try {
            db.sql("insert into mock_receipt(id,business_id,event_type) values(?,?,?)")
                    .params(id, tenant, e.eventType())
                    .update();
        } catch (org.springframework.dao.DuplicateKeyException duplicate) {
            // Получатель уже зафиксировал это событие, повторная доставка успешна.
        }
    }

    public record Delivery(
            UUID id,
            UUID bookingId,
            int revision,
            String eventType,
            String status,
            int attempts,
            String lastError) {}

    public record Log(
            UUID integrationKey, String mockMode, List<Delivery> deliveries, long received) {}

    public record Config(String mode) {}

    @GetMapping("/api/admin/integration")
    public Log log(HttpSession session) {
        UUID tenant = studios.requireOwner(SessionUtil.phone(session)).id();
        var rows =
                db.sql(
                                "select * from delivery where business_id=? order by next_at desc"
                                    + " fetch first 100 rows only")
                        .param(tenant)
                        .query(Delivery.class)
                        .list();
        return new Log(
                db.sql("select integration_key from business where id=?")
                        .param(tenant)
                        .query(UUID.class)
                        .single(),
                db.sql("select mock_mode from business where id=?")
                        .param(tenant)
                        .query(String.class)
                        .single(),
                rows,
                db.sql("select count(*) from mock_receipt where business_id=?")
                        .param(tenant)
                        .query(Long.class)
                        .single());
    }

    @PutMapping("/api/admin/integration")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void configure(HttpSession session, @RequestBody Config cfg) {
        UUID tenant = studios.requireOwner(SessionUtil.phone(session)).id();
        if (!List.of("ok", "fail").contains(Objects.toString(cfg.mode(), "")))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        db.sql("update business set mock_mode=? where id=?").params(cfg.mode(), tenant).update();
    }
}
