package com.example.booking.web;

import com.example.booking.domain.Rental.*;
import com.example.booking.service.*;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api")
public class ClientController {
    private final StudioService studios;
    private final BookingService bookings;

    public ClientController(StudioService studios, BookingService bookings) {
        this.studios = studios;
        this.bookings = bookings;
    }

    public record Profile(String phone, Business business) {}

    @GetMapping("/me")
    public Profile me(HttpSession session) {
        String phone = SessionUtil.phone(session);
        return new Profile(phone, studios.owned(phone).orElse(null));
    }

    @GetMapping("/me/bookings")
    public List<History> history(HttpSession session) {
        return bookings.history(SessionUtil.phone(session));
    }

    @PostMapping("/bookings/{id}/cancel")
    public Booking cancel(
            HttpSession session,
            @RequestHeader("Idempotency-Key") UUID key,
            @PathVariable UUID id,
            @Valid @RequestBody Change form) {
        return bookings.cancel(SessionUtil.phone(session), key, id, form, false);
    }
}
