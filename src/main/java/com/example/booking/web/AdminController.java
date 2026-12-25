package com.example.booking.web;

import com.example.booking.domain.User;
import com.example.booking.repo.UserRepo;
import com.example.booking.service.BookingService;
import com.example.booking.service.ScheduleService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final UserRepo userRepo;
    private final ScheduleService scheduleService;
    private final BookingService bookingService;

    public AdminController(UserRepo userRepo, ScheduleService scheduleService, BookingService bookingService) {
        this.userRepo = userRepo;
        this.scheduleService = scheduleService;
        this.bookingService = bookingService;
    }

    @GetMapping("/schedule")
    public Dtos.ScheduleView schedule(HttpSession session) {
        return scheduleService.get(requireAdmin(session));
    }

    @PutMapping("/schedule")
    public Dtos.ScheduleView saveSchedule(@RequestBody Dtos.ScheduleRequest req, HttpSession session) {
        return scheduleService.save(requireAdmin(session), req);
    }

    @PostMapping("/schedule/preview")
    public Map<String, Integer> preview(@RequestBody Dtos.ScheduleRequest req, HttpSession session) {
        return Map.of("affectedBookings", scheduleService.previewConflicts(requireAdmin(session), req));
    }

    @GetMapping("/bookings")
    public List<Dtos.AdminSlotView> bookings(HttpSession session) {
        return bookingService.adminBookings(requireAdmin(session));
    }

    @PostMapping("/slots/{slotId}/cancel")
    public Map<String, Integer> cancelSlot(@PathVariable Long slotId,
                                           @RequestBody(required = false) Dtos.CancelSlotRequest req,
                                           HttpSession session) {
        String reason = req != null && req.reason() != null ? req.reason() : "Преподаватель заболел";
        int cancelled = bookingService.cancelSlot(requireAdmin(session), slotId, reason);
        return Map.of("cancelledBookings", cancelled);
    }

    private Long requireAdmin(HttpSession session) {
        Long id = SessionUtil.requireUser(session);
        User u = userRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!u.isAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Требуются права администратора");
        }
        return id;
    }
}
