package com.example.booking.domain;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;

public final class Rental {
    private Rental() {}

    public record Business(UUID id, String name) {}

    public record BusinessInput(@NotBlank @Size(max = 100) String name) {}

    public record Rate(
            @Min(1) @Max(7) int weekday,
            @NotNull LocalTime starts,
            @NotNull LocalTime ends,
            @Min(1) @Max(1440) int minMinutes,
            @NotNull @Positive @Digits(integer = 10, fraction = 2) BigDecimal hourlyRate) {}

    public record RoomInput(
            @NotBlank @Size(max = 100) String name,
            @NotEmpty Set<@NotNull @Min(1) @Max(7) Integer> weekdays,
            @NotNull LocalTime opens,
            @NotNull LocalTime closes,
            @NotNull @Positive @Digits(integer = 10, fraction = 2) BigDecimal hourlyRate,
            @NotNull @Size(max = 100) List<@NotNull @Valid Rate> tariffs) {}

    public record Room(
            UUID id,
            String name,
            Set<Integer> weekdays,
            LocalTime opens,
            LocalTime closes,
            BigDecimal hourlyRate,
            List<Rate> tariffs) {}

    public record Interval(
            @NotNull UUID roomId, @NotNull LocalDateTime starts, @NotNull LocalDateTime ends) {}

    public record Create(
            @Valid @NotNull Interval interval,
            String clientPhone,
            @PositiveOrZero BigDecimal expectedAmount) {}

    public record Move(
            @Valid @NotNull Interval interval,
            @Min(1) int revision,
            @PositiveOrZero BigDecimal expectedAmount) {}

    public record Change(@Min(1) int revision) {}

    public record Incoming(
            @NotNull UUID bookingId,
            @Pattern(regexp = "CONFIRMED|CANCELLED") @NotNull String status,
            @Min(1) int revision) {}

    public record Booking(
            UUID id,
            UUID businessId,
            UUID roomId,
            String clientPhone,
            LocalDateTime starts,
            LocalDateTime ends,
            BigDecimal amount,
            String status,
            int revision,
            OffsetDateTime cancelledAt,
            String cancelledBy) {
        public Booking {
            // Снимок ответа и запись из БД должны представлять время отмены одинаково.
            if (cancelledAt != null) {
                cancelledAt = cancelledAt.withOffsetSameInstant(ZoneOffset.UTC);
            }
        }
    }

    public record Busy(UUID roomId, LocalDateTime starts, LocalDateTime ends) {}

    public record Calendar(Business business, String timezone, List<Room> rooms, List<Busy> busy) {}

    public record History(Booking booking, String businessName, String roomName) {}

    public record Event(
            UUID eventId,
            String eventType,
            UUID businessId,
            UUID bookingId,
            UUID roomId,
            int revision,
            String status,
            LocalDateTime starts,
            LocalDateTime ends,
            BigDecimal amount) {}
}
