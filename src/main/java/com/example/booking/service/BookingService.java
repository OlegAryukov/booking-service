package com.example.booking.service;

import com.example.booking.domain.*;
import com.example.booking.repo.BookingRepo;
import com.example.booking.repo.SlotRepo;
import com.example.booking.repo.UserRepo;
import com.example.booking.web.Dtos;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Бронирование и отмена. Инварианты: bookedCount = число ACTIVE броней слота,
 * атомарный инкремент с проверкой capacity и status, уникальность active_ref.
 */
@Service
public class BookingService {

    private final SlotRepo slotRepo;
    private final BookingRepo bookingRepo;
    private final UserRepo userRepo;
    private final AuthService auth;
    private final WebhookService webhook;

    public BookingService(SlotRepo slotRepo, BookingRepo bookingRepo, UserRepo userRepo,
                          AuthService auth, WebhookService webhook) {
        this.slotRepo = slotRepo;
        this.bookingRepo = bookingRepo;
        this.userRepo = userRepo;
        this.auth = auth;
        this.webhook = webhook;
    }

    @Transactional
    public Dtos.BookingResult book(UUID token, Long slotId, Dtos.BookingRequest req) {
        auth.consumeCode(req.phone(), req.code());

        Slot slot = slotRepo.findById(slotId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Слот не найден"));
        User admin = userRepo.findByCalendarToken(token)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Календарь не найден"));
        if (!slot.getAdminId().equals(admin.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Слот другого администратора");
        }
        if (slot.getStatus() != Slot.Status.ACTIVE || !slot.getStartAt().isAfter(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Слот недоступен");
        }

        String phone = Phone.normalize(req.phone());
        User client = userRepo.findByPhone(phone)
                .orElseGet(() -> userRepo.save(new User(phone, req.firstName(), req.lastName())));
        client.setFirstName(req.firstName());
        client.setLastName(req.lastName());

        Optional<Booking> existing = bookingRepo
                .findFirstBySlotIdAndClientIdAndStatus(slotId, client.getId(), Booking.Status.ACTIVE);
        if (existing.isPresent()) {
            return new Dtos.BookingResult(existing.get().getId(), "ACTIVE", client.getId());
        }

        int updated = slotRepo.tryIncrement(slotId, Slot.Status.ACTIVE);
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    slot.getStatus() == Slot.Status.CANCELLED ? "Занятие отменено" : "Свободных мест нет");
        }

        Booking b = new Booking(slotId, client.getId());
        b.setActiveRef(slotId + ":" + client.getId());
        try {
            b = bookingRepo.save(b);
        } catch (DataIntegrityViolationException e) {
            // гонка двух параллельных запросов одного клиента: откат вернёт и инкремент
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Вы уже записаны на это время");
        }

        webhook.enqueue("booking.created", createdPayload(slot, admin, client, b.getId()));
        return new Dtos.BookingResult(b.getId(), "ACTIVE", client.getId());
    }

    @Transactional
    public void cancelByClient(Long clientId, Long bookingId) {
        Booking b = bookingRepo.findById(bookingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Запись не найдена"));
        if (!b.getClientId().equals(clientId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Это не ваша запись");
        }
        if (b.getStatus() != Booking.Status.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Запись уже отменена");
        }
        Slot slot = slotRepo.findById(b.getSlotId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Слот не найден"));
        if (!slot.getStartAt().isAfter(Instant.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Запись уже прошла");
        }

        int cancelled = bookingRepo.cancel(bookingId, Booking.Status.ACTIVE, Booking.Status.CANCELLED,
                Instant.now(), Booking.CancelledBy.CLIENT, null);
        if (cancelled == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Запись уже отменена");
        }
        slotRepo.decrement(b.getSlotId());
        webhook.enqueue("booking.cancelled", cancelledPayload(slot, b, "CLIENT", null));
    }

    @Transactional
    public int cancelSlot(Long adminId, Long slotId, String reason) {
        Slot slot = slotRepo.findByIdAndAdminId(slotId, adminId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Слот не найден"));
        return cancelSlotWithBookings(slot, reason);
    }

    @Transactional
    public int cancelSlotWithBookings(Slot slot, String reason) {
        if (slot.getStatus() == Slot.Status.CANCELLED) {
            return 0;
        }
        slotRepo.markCancelled(slot.getId(), Slot.Status.ACTIVE, Slot.Status.CANCELLED, Instant.now(), reason);
        List<Booking> actives = bookingRepo.findBySlotIdAndStatus(slot.getId(), Booking.Status.ACTIVE);
        for (Booking b : actives) {
            bookingRepo.cancel(b.getId(), Booking.Status.ACTIVE, Booking.Status.CANCELLED,
                    Instant.now(), Booking.CancelledBy.ADMIN, reason);
            webhook.enqueue("booking.cancelled", cancelledPayload(slot, b, "ADMIN", reason));
        }
        return actives.size();
    }

    @Transactional(readOnly = true)
    public List<Dtos.BookingView> listForClient(Long clientId) {
        List<Booking> bookings = bookingRepo.findByClientIdOrderByCreatedAtDesc(clientId);
        if (bookings.isEmpty()) {
            return List.of();
        }
        Map<Long, Slot> slots = slotRepo.findAllById(bookings.stream().map(Booking::getSlotId).toList())
                .stream().collect(Collectors.toMap(Slot::getId, Function.identity()));
        Map<Long, User> admins = userRepo.findAllById(
                        slots.values().stream().map(Slot::getAdminId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(User::getId, Function.identity()));

        Instant now = Instant.now();
        return bookings.stream().map(b -> {
            Slot s = slots.get(b.getSlotId());
            User a = admins.get(s.getAdminId());
            return new Dtos.BookingView(
                    b.getId(), s.getStartAt(), adminLabel(a), b.getStatus().name(),
                    b.getCancelReason(), s.getStartAt().isAfter(now));
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<Dtos.AdminSlotView> adminBookings(Long adminId) {
        List<Slot> slots = slotRepo.findByAdminIdAndStartAtGreaterThanOrderByStartAtAsc(adminId, Instant.now());
        if (slots.isEmpty()) {
            return List.of();
        }
        Map<Long, List<Booking>> bySlot = bookingRepo
                .findBySlotIdIn(slots.stream().map(Slot::getId).toList())
                .stream().filter(b -> b.getStatus() == Booking.Status.ACTIVE)
                .collect(Collectors.groupingBy(Booking::getSlotId));

        Set<Long> clientIds = bySlot.values().stream().flatMap(List::stream)
                .map(Booking::getClientId).collect(Collectors.toSet());
        Map<Long, User> clients = userRepo.findAllById(clientIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));

        return slots.stream().map(s -> {
            List<Dtos.AdminBookingView> bs = bySlot.getOrDefault(s.getId(), List.of()).stream()
                    .map(b -> {
                        User c = clients.get(b.getClientId());
                        return new Dtos.AdminBookingView(b.getId(), c.getFirstName(), c.getLastName(),
                                Phone.display(c.getPhone()), b.getStatus().name());
                    }).toList();
            return new Dtos.AdminSlotView(s.getId(), s.getStartAt(), s.getCapacity(),
                    s.getBookedCount(), s.getStatus().name(), bs);
        }).toList();
    }

    private String adminLabel(User a) {
        return (a.getBusinessName() != null && !a.getBusinessName().isBlank())
                ? a.getBusinessName()
                : a.getFirstName() + " " + a.getLastName();
    }

    private Map<String, Object> createdPayload(Slot slot, User admin, User client, Long bookingId) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("eventId", UUID.randomUUID().toString());
        p.put("eventType", "booking.created");
        p.put("occurredAt", Instant.now().toString());
        p.put("booking", Map.of(
                "id", bookingId,
                "slotStart", slot.getStartAt().toString(),
                "durationMinutes", 60));
        p.put("admin", Map.of("id", admin.getId(), "name", admin.getFirstName() + " " + admin.getLastName(),
                "business", adminLabel(admin)));
        p.put("client", Map.of("id", client.getId(), "name", client.getFirstName() + " " + client.getLastName(),
                "phone", Phone.display(client.getPhone())));
        return p;
    }

    private Map<String, Object> cancelledPayload(Slot slot, Booking b, String by, String reason) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("eventId", UUID.randomUUID().toString());
        p.put("eventType", "booking.cancelled");
        p.put("occurredAt", Instant.now().toString());
        p.put("bookingId", b.getId());
        p.put("slotStart", slot.getStartAt().toString());
        p.put("cancelledBy", by);
        p.put("reason", reason);
        return p;
    }
}
