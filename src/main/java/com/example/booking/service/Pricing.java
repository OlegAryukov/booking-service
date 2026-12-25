package com.example.booking.service;

import static org.springframework.http.HttpStatus.*;

import com.example.booking.domain.Rental.*;

import org.springframework.web.server.ResponseStatusException;

import java.math.*;
import java.time.*;
import java.time.temporal.ChronoUnit;

final class Pricing {
    private Pricing() {}

    static void validate(RoomInput room) {
        if (!validWindow(room.opens(), room.closes())) throw bad("Проверьте часы работы");
        for (int i = 0; i < room.tariffs().size(); i++) {
            Rate r = room.tariffs().get(i);
            if (!validWindow(r.starts(), r.ends())
                    || !room.weekdays().contains(r.weekday())
                    || r.starts().isBefore(room.opens())
                    || r.ends().isAfter(room.closes())) {
                throw bad("Тариф выходит за часы работы");
            }
            for (Rate earlier : room.tariffs().subList(0, i)) {
                if (r.weekday() == earlier.weekday()
                        && r.minMinutes() == earlier.minMinutes()
                        && r.starts().isBefore(earlier.ends())
                        && earlier.starts().isBefore(r.ends())) {
                    throw bad("Пересечение тарифов с одинаковым порогом длительности");
                }
            }
        }
    }

    private static boolean validWindow(LocalTime from, LocalTime to) {
        return from.equals(from.truncatedTo(ChronoUnit.MINUTES))
                && to.equals(to.truncatedTo(ChronoUnit.MINUTES))
                && from.isBefore(to);
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(BAD_REQUEST, message);
    }

    static BigDecimal quote(Room room, Interval interval, LocalDateTime now) {
        var from = interval.starts();
        var to = interval.ends();
        if (!from.isAfter(now))
            throw new ResponseStatusException(CONFLICT, "Время начала уже прошло");
        if (!from.toLocalDate().equals(to.toLocalDate())
                || !validWindow(from.toLocalTime(), to.toLocalTime()))
            throw bad("Выберите минуты начала и окончания в пределах одного дня");
        int day = from.getDayOfWeek().getValue();
        if (!room.weekdays().contains(day)
                || from.toLocalTime().isBefore(room.opens())
                || to.toLocalTime().isAfter(room.closes()))
            throw new ResponseStatusException(CONFLICT, "Зал закрыт в выбранное время");

        long duration = ChronoUnit.MINUTES.between(from, to);
        // Порог зависит от длительности всего заказа. Округление одно, в конце.
        BigDecimal total = BigDecimal.ZERO;
        var edges = new java.util.TreeSet<LocalTime>();
        edges.add(from.toLocalTime());
        edges.add(to.toLocalTime());
        var eligible =
                room.tariffs().stream()
                        .filter(
                                r ->
                                        r.weekday() == day
                                                && r.minMinutes() <= duration
                                                && r.starts().isBefore(to.toLocalTime())
                                                && r.ends().isAfter(from.toLocalTime()))
                        .toList();
        for (Rate r : eligible) {
            if (r.starts().isAfter(from.toLocalTime())) edges.add(r.starts());
            if (r.ends().isBefore(to.toLocalTime())) edges.add(r.ends());
        }
        LocalTime left = edges.first();
        for (LocalTime right : edges.tailSet(left, false)) {
            BigDecimal rate = room.hourlyRate();
            int threshold = 0;
            for (Rate r : eligible) {
                if (!left.isBefore(r.starts())
                        && left.isBefore(r.ends())
                        && r.minMinutes() > threshold) {
                    rate = r.hourlyRate();
                    threshold = r.minMinutes();
                }
            }
            total =
                    total.add(
                            rate.multiply(
                                    BigDecimal.valueOf(ChronoUnit.MINUTES.between(left, right))));
            left = right;
        }
        return total.divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
    }
}
