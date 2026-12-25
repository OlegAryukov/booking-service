package com.example.booking.service;

import com.example.booking.config.AppProperties;
import com.example.booking.domain.Schedule;
import com.example.booking.domain.Slot;
import com.example.booking.domain.User;
import com.example.booking.repo.ScheduleRepo;
import com.example.booking.repo.SlotRepo;
import com.example.booking.repo.UserRepo;
import com.example.booking.web.Dtos;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Расписание и генерация слотов. Перегенерация идемпотентна и не трогает занятые слоты
 * (заморозка); конфликтующие брони отменяются только по явному confirmCancelAffected.
 */
@Service
public class ScheduleService {

    private final ScheduleRepo scheduleRepo;
    private final SlotRepo slotRepo;
    private final UserRepo userRepo;
    private final BookingService bookingService;
    private final AppProperties props;

    public ScheduleService(ScheduleRepo scheduleRepo, SlotRepo slotRepo, UserRepo userRepo,
                           BookingService bookingService, AppProperties props) {
        this.scheduleRepo = scheduleRepo;
        this.slotRepo = slotRepo;
        this.userRepo = userRepo;
        this.bookingService = bookingService;
        this.props = props;
    }

    @Transactional
    public Dtos.ScheduleView save(Long adminId, Dtos.ScheduleRequest req) {
        Schedule.Type type = parseType(req.type());
        validate(req, type);

        Schedule s = scheduleRepo.findByAdminId(adminId).orElseGet(() -> new Schedule(adminId));
        s.setWorkingDays(String.join(",", req.workingDays()));
        s.setTimeFrom(req.timeFrom());
        s.setTimeTo(req.timeTo());
        s.setType(type);
        s.setMaxParticipants(type == Schedule.Type.GROUP ? req.maxParticipants() : null);
        s.setUpdatedAt(Instant.now());
        scheduleRepo.save(s);

        boolean confirm = Boolean.TRUE.equals(req.confirmCancelAffected());
        regenerate(adminId, s, confirm);

        return view(adminId, s);
    }

    @Transactional(readOnly = true)
    public Dtos.ScheduleView get(Long adminId) {
        User u = userRepo.findById(adminId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Админ не найден"));
        Schedule s = scheduleRepo.findByAdminId(adminId).orElse(null);
        if (s == null) {
            return new Dtos.ScheduleView("", "", "", null, null, "/c/" + u.getCalendarToken());
        }
        return view(adminId, s);
    }

    /** Сколько будущих броней затронет данное расписание при confirmCancelAffected. */
    @Transactional(readOnly = true)
    public int previewConflicts(Long adminId, Dtos.ScheduleRequest req) {
        Schedule.Type type = parseType(req.type());
        validate(req, type);
        Schedule s = scheduleRepo.findByAdminId(adminId).orElseGet(() -> new Schedule(adminId));
        s.setWorkingDays(String.join(",", req.workingDays()));
        s.setTimeFrom(req.timeFrom());
        s.setTimeTo(req.timeTo());
        s.setType(type);
        s.setMaxParticipants(type == Schedule.Type.GROUP ? req.maxParticipants() : null);

        Set<Instant> target = targetStarts(s);
        Instant now = Instant.now();
        return (int) slotRepo.findByAdminIdAndStartAtGreaterThanOrderByStartAtAsc(adminId, now).stream()
                .filter(sl -> sl.getBookedCount() > 0 && !target.contains(sl.getStartAt()))
                .count();
    }

    private void regenerate(Long adminId, Schedule s, boolean confirm) {
        Set<Instant> target = targetStarts(s);
        Instant now = Instant.now();
        List<Slot> existing = slotRepo.findByAdminIdAndStartAtGreaterThanOrderByStartAtAsc(adminId, now);

        for (Slot sl : existing) {
            if (target.contains(sl.getStartAt())) {
                continue;
            }
            if (sl.getBookedCount() > 0) {
                if (confirm) {
                    bookingService.cancelSlotWithBookings(sl, "schedule_changed");
                }
                // иначе — заморозка: занятый слот остаётся как есть
            } else {
                slotRepo.delete(sl);
            }
        }

        Set<Instant> existingStarts = existing.stream().map(Slot::getStartAt).collect(Collectors.toSet());
        int capacity = s.getType() == Schedule.Type.SINGLE ? 1 : s.getMaxParticipants();
        for (Instant start : target) {
            if (!existingStarts.contains(start)) {
                slotRepo.save(new Slot(adminId, start, capacity));
            }
        }
    }

    private Set<Instant> targetStarts(Schedule s) {
        ZoneId zone = ZoneId.of(props.timezone());
        LocalDate today = LocalDate.now(zone);
        Instant lead = Instant.now().plus(Duration.ofMinutes(30));
        Set<Instant> starts = new HashSet<>();
        for (int d = 0; d < props.slotHorizonDays(); d++) {
            LocalDate date = today.plusDays(d);
            if (!s.workingDaySet().contains(date.getDayOfWeek())) {
                continue;
            }
            LocalTime t = s.getTimeFrom();
            while (!t.plusMinutes(60).isAfter(s.getTimeTo())) {
                Instant start = ZonedDateTime.of(date, t, zone).toInstant();
                if (start.isAfter(lead)) {
                    starts.add(start);
                }
                t = t.plusMinutes(60);
            }
        }
        return starts;
    }

    private Dtos.ScheduleView view(Long adminId, Schedule s) {
        User u = userRepo.findById(adminId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Админ не найден"));
        return new Dtos.ScheduleView(
                s.getWorkingDays(),
                s.getTimeFrom() == null ? "" : s.getTimeFrom().toString(),
                s.getTimeTo() == null ? "" : s.getTimeTo().toString(),
                s.getType() == null ? null : s.getType().name(),
                s.getMaxParticipants(),
                "/c/" + u.getCalendarToken());
    }

    private Schedule.Type parseType(String type) {
        if (type == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Укажите формат записи");
        }
        try {
            return Schedule.Type.valueOf(type);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Формат записи: SINGLE или GROUP");
        }
    }

    private void validate(Dtos.ScheduleRequest req, Schedule.Type type) {
        if (req.workingDays() == null || req.workingDays().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Выберите хотя бы один рабочий день");
        }
        for (String d : req.workingDays()) {
            try {
                DayOfWeek.valueOf(d);
            } catch (Exception e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Неизвестный день недели: " + d);
            }
        }
        if (req.timeFrom() == null || req.timeTo() == null || !req.timeFrom().isBefore(req.timeTo())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Время начала должно быть раньше окончания");
        }
        if (type == Schedule.Type.GROUP
                && (req.maxParticipants() == null || req.maxParticipants() < 2 || req.maxParticipants() > 100)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "maxParticipants для группового формата: 2..100");
        }
    }
}
