package com.example.booking.web;

import com.example.booking.domain.User;
import com.example.booking.repo.UserRepo;
import com.example.booking.service.BookingService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class ClientController {

    private final UserRepo userRepo;
    private final BookingService bookingService;

    public ClientController(UserRepo userRepo, BookingService bookingService) {
        this.userRepo = userRepo;
        this.bookingService = bookingService;
    }

    @GetMapping("/me")
    public Dtos.UserView me(HttpSession session) {
        Long id = SessionUtil.requireUser(session);
        return Dtos.of(userRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED)));
    }

    @GetMapping("/me/bookings")
    public List<Dtos.BookingView> myBookings(HttpSession session) {
        return bookingService.listForClient(SessionUtil.requireUser(session));
    }

    @PostMapping("/bookings/{id}/cancel")
    public Map<String, String> cancel(@PathVariable Long id, HttpSession session) {
        bookingService.cancelByClient(SessionUtil.requireUser(session), id);
        return Map.of("status", "CANCELLED");
    }
}
