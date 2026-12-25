package com.example.booking.domain;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Недельный шаблон расписания администратора: дни недели + один интервал времени + формат.
 * Слоты (60 минут) генерируются из этого шаблона на {@code app.slot-horizon-days} вперёд.
 */
@Entity
@Table(name = "schedule")
public class Schedule {

    public enum Type { SINGLE, GROUP }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private Long adminId;

    /** DayOfWeek.name() через запятую, например "MON,TUE,WED". */
    @Column(nullable = false)
    private String workingDays;

    @Column(nullable = false)
    private LocalTime timeFrom;

    @Column(nullable = false)
    private LocalTime timeTo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Type type;

    private Integer maxParticipants;

    @Column(nullable = false)
    private Instant updatedAt;

    protected Schedule() {
    }

    public Schedule(Long adminId) {
        this.adminId = adminId;
        this.updatedAt = Instant.now();
    }

    public Set<java.time.DayOfWeek> workingDaySet() {
        return Arrays.stream(workingDays.split(","))
                .filter(s -> !s.isBlank())
                .map(java.time.DayOfWeek::valueOf)
                .collect(Collectors.toSet());
    }

    public Long getId() { return id; }
    public Long getAdminId() { return adminId; }
    public String getWorkingDays() { return workingDays; }
    public LocalTime getTimeFrom() { return timeFrom; }
    public LocalTime getTimeTo() { return timeTo; }
    public Type getType() { return type; }
    public Integer getMaxParticipants() { return maxParticipants; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void setWorkingDays(String workingDays) { this.workingDays = workingDays; }
    public void setTimeFrom(LocalTime timeFrom) { this.timeFrom = timeFrom; }
    public void setTimeTo(LocalTime timeTo) { this.timeTo = timeTo; }
    public void setType(Type type) { this.type = type; }
    public void setMaxParticipants(Integer maxParticipants) { this.maxParticipants = maxParticipants; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
