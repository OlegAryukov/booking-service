package com.example.booking.web;

import com.example.booking.domain.User;

import java.time.Instant;
import java.time.LocalTime;
import java.util.List;

/** DTO-контракты контроллеров. */
public final class Dtos {

    private Dtos() {}

    public static UserView of(User u) {
        return new UserView(u.getId(), u.getPhone(), u.getFirstName(), u.getLastName(),
                u.getBusinessName(), u.isAdmin());
    }

    public record UserView(Long id, String phone, String firstName, String lastName,
                           String businessName, boolean admin) {}

    public record VerifyResponse(UserView user, boolean needsRegistration, String registrationTicket) {}

    public record RegisterRequest(String firstName, String lastName, String businessName, String registrationTicket) {}

    public record RequestCodeRequest(String phone) {}
    public record VerifyRequest(String phone, String code) {}

    public record ScheduleRequest(List<String> workingDays, LocalTime timeFrom, LocalTime timeTo,
                                  String type, Integer maxParticipants, Boolean confirmCancelAffected) {}

    public record ScheduleView(String workingDays, String timeFrom, String timeTo,
                               String type, Integer maxParticipants, String calendarLink) {}

    public record SlotView(Long id, Instant startAt, int capacity, int bookedCount, String status) {
        public int freeSeats() { return capacity - bookedCount; }
    }

    public record BookingRequest(Long slotId, String firstName, String lastName, String phone, String code) {}

    public record BookingResult(Long id, String status, Long clientId) {}

    public record BookingView(Long id, Instant slotStart, String adminName, String status,
                              String cancelReason, boolean upcoming) {}

    public record AdminBookingView(Long id, String firstName, String lastName, String phone, String status) {}

    public record AdminSlotView(Long slotId, Instant startAt, int capacity, int bookedCount,
                                String status, List<AdminBookingView> bookings) {}

    public record CancelSlotRequest(String reason) {}

    public record MockConfigRequest(String mode) {}
}
