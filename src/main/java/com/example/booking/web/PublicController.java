package com.example.booking.web;

import com.example.booking.domain.Slot;
import com.example.booking.repo.SlotRepo;
import com.example.booking.repo.UserRepo;
import com.example.booking.service.BookingService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/public/calendars/{token}")
public class PublicController {

    private final UserRepo userRepo;
    private final SlotRepo slotRepo;
    private final BookingService bookingService;

    public PublicController(UserRepo userRepo, SlotRepo slotRepo, BookingService bookingService) {
        this.userRepo = userRepo;
        this.slotRepo = slotRepo;
        this.bookingService = bookingService;
    }

    @GetMapping
    public List<Dtos.SlotView> slots(@PathVariable String token) {
        var admin = userRepo.findByCalendarToken(UUID.fromString(token))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Календарь не найден"));
        return slotRepo
                .findByAdminIdAndStatusAndStartAtGreaterThanOrderByStartAtAsc(
                        admin.getId(), Slot.Status.ACTIVE, Instant.now())
                .stream()
                .map(s -> new Dtos.SlotView(s.getId(), s.getStartAt(), s.getCapacity(),
                        s.getBookedCount(), s.getStatus().name()))
                .toList();
    }

    @PostMapping("/bookings")
    public Dtos.BookingResult book(@PathVariable String token,
                                   @RequestBody Dtos.BookingRequest req,
                                   HttpSession session) {
        Dtos.BookingResult r = bookingService.book(UUID.fromString(token), req.slotId(), req);
        // клиент только что подтвердил телефон — открываем сессию, чтобы он сразу попал в кабинет
        session.setAttribute("userId", r.clientId());
        return r;
    }
}
