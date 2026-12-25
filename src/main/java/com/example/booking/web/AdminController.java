package com.example.booking.web;

import com.example.booking.domain.Rental.*;
import com.example.booking.service.*;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final StudioService studios;
    private final BookingService bookings;

    public AdminController(StudioService studios, BookingService bookings) {
        this.studios = studios;
        this.bookings = bookings;
    }

    @PostMapping("/business")
    @ResponseStatus(HttpStatus.CREATED)
    public Business business(
            HttpSession session,
            @RequestHeader("Idempotency-Key") UUID key,
            @Valid @RequestBody BusinessInput form) {
        return studios.create(SessionUtil.phone(session), key, form);
    }

    @PostMapping("/rooms")
    @ResponseStatus(HttpStatus.CREATED)
    public Room createRoom(
            HttpSession session,
            @RequestHeader("Idempotency-Key") UUID key,
            @Valid @RequestBody RoomInput form) {
        return studios.saveRoom(SessionUtil.phone(session), key, null, form);
    }

    @PutMapping("/rooms/{id}")
    public Room editRoom(
            HttpSession session,
            @RequestHeader("Idempotency-Key") UUID key,
            @PathVariable UUID id,
            @Valid @RequestBody RoomInput form) {
        return studios.saveRoom(SessionUtil.phone(session), key, id, form);
    }

    @GetMapping("/bookings")
    public List<Booking> day(HttpSession session, @RequestParam LocalDate date) {
        return bookings.adminDay(SessionUtil.phone(session), date);
    }

    @PostMapping("/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    public Booking create(
            HttpSession session,
            @RequestHeader("Idempotency-Key") UUID key,
            @Valid @RequestBody Create form) {
        return bookings.create(SessionUtil.phone(session), null, key, form, true);
    }

    @PostMapping("/bookings/{id}/quote")
    public java.math.BigDecimal quoteMove(
            HttpSession session, @PathVariable UUID id, @Valid @RequestBody Move form) {
        return bookings.quoteMove(SessionUtil.phone(session), id, form);
    }

    @PutMapping("/bookings/{id}")
    public Booking move(
            HttpSession session,
            @RequestHeader("Idempotency-Key") UUID key,
            @PathVariable UUID id,
            @Valid @RequestBody Move form) {
        return bookings.move(SessionUtil.phone(session), key, id, form);
    }

    @PostMapping("/bookings/{id}/cancel")
    public Booking cancel(
            HttpSession session,
            @RequestHeader("Idempotency-Key") UUID key,
            @PathVariable UUID id,
            @Valid @RequestBody Change form) {
        return bookings.cancel(SessionUtil.phone(session), key, id, form, true);
    }
}
