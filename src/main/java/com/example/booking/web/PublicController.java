package com.example.booking.web;

import com.example.booking.domain.Rental.*;
import com.example.booking.service.*;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@RestController
@RequestMapping("/api/public/calendars/{business}")
public class PublicController {
    private final StudioService studios;
    private final BookingService bookings;

    public PublicController(StudioService studios, BookingService bookings) {
        this.studios = studios;
        this.bookings = bookings;
    }

    @GetMapping
    public Calendar calendar(@PathVariable UUID business, @RequestParam LocalDate date) {
        return studios.calendar(business, date);
    }

    @PostMapping("/quote")
    public BigDecimal quote(@PathVariable UUID business, @Valid @RequestBody Interval interval) {
        return bookings.quote(business, interval);
    }

    @PostMapping("/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    public Booking create(
            @PathVariable UUID business,
            HttpSession session,
            @RequestHeader("Idempotency-Key") UUID key,
            @Valid @RequestBody Create form) {
        return bookings.create(SessionUtil.phone(session), business, key, form, false);
    }
}
