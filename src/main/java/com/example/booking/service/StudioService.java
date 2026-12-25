package com.example.booking.service;

import static org.springframework.http.HttpStatus.*;

import com.example.booking.domain.Rental.*;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class StudioService {
    private final JdbcClient db;
    private final Commands commands;
    private final ZoneId zone;

    public LocalDateTime localNow() {
        return LocalDateTime.now(zone);
    }

    public StudioService(
            JdbcClient db, Commands commands, @Value("${app.timezone}") String timezone) {
        this.db = db;
        this.commands = commands;
        this.zone = ZoneId.of(timezone);
    }

    public Optional<Business> owned(String phone) {
        return db.sql("select id,name from business where owner_phone=?")
                .param(phone)
                .query(Business.class)
                .optional();
    }

    public Business requireOwner(String phone) {
        return owned(phone)
                .orElseThrow(() -> new ResponseStatusException(FORBIDDEN, "Создайте бизнес"));
    }

    public Business byId(UUID id) {
        return db.sql("select id,name from business where id=?")
                .param(id)
                .query(Business.class)
                .optional()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Компания не найдена"));
    }

    @Transactional
    public Business create(String phone, UUID key, BusinessInput form) {
        return commands.run(
                phone,
                null,
                key,
                List.of("business", form),
                Business.class,
                () -> {
                    if (owned(phone).isPresent())
                        throw new ResponseStatusException(CONFLICT, "Бизнес уже создан");
                    var business = new Business(UUID.randomUUID(), form.name().strip());
                    db.sql(
                                    "insert into business(id,name,owner_phone,integration_key)"
                                        + " values(?,?,?,?)")
                            .params(business.id(), business.name(), phone, UUID.randomUUID())
                            .update();
                    return business;
                });
    }

    @Transactional
    public Room saveRoom(String phone, UUID key, UUID id, RoomInput form) {
        UUID business = requireOwner(phone).id();
        var orderedDays = new TreeSet<>(form.weekdays());
        String days = orderedDays.stream().map(String::valueOf).collect(Collectors.joining(","));
        return commands.run(
                phone,
                null,
                key,
                List.of(
                        "room",
                        Objects.toString(id, "new"),
                        form.name(),
                        days,
                        form.opens(),
                        form.closes(),
                        form.hourlyRate(),
                        form.tariffs()),
                Room.class,
                () -> {
                    Pricing.validate(form);
                    UUID room = id == null ? UUID.randomUUID() : id;
                    if (id == null) {
                        db.sql(
                                        "insert into"
                                            + " room(business_id,id,name,weekdays,opens,closes,hourly_rate)"
                                            + " values(?,?,?,?,?,?,?)")
                                .params(
                                        business,
                                        room,
                                        form.name().strip(),
                                        days,
                                        form.opens(),
                                        form.closes(),
                                        form.hourlyRate())
                                .update();
                    } else {
                        lockRoom(business, id);
                        db.sql(
                                        "update room set"
                                            + " name=?,weekdays=?,opens=?,closes=?,hourly_rate=?"
                                            + " where id=?")
                                .params(
                                        form.name().strip(),
                                        days,
                                        form.opens(),
                                        form.closes(),
                                        form.hourlyRate(),
                                        id)
                                .update();
                        db.sql("delete from tariff where room_id=?").param(id).update();
                    }
                    for (Rate r : form.tariffs()) {
                        db.sql(
                                        "insert into"
                                            + " tariff(room_id,weekday,starts,ends,min_minutes,hourly_rate)"
                                            + " values(?,?,?,?,?,?)")
                                .params(
                                        room,
                                        r.weekday(),
                                        r.starts(),
                                        r.ends(),
                                        r.minMinutes(),
                                        r.hourlyRate())
                                .update();
                    }
                    return room(business, room);
                });
    }

    void lockRoom(UUID business, UUID room) {
        db.sql("select id from room where business_id=? and id=? for update")
                .params(business, room)
                .query(UUID.class)
                .optional()
                .orElseThrow(StudioService::missingRoom);
    }

    private static ResponseStatusException missingRoom() {
        return new ResponseStatusException(NOT_FOUND, "Зал не найден");
    }

    record RoomRow(
            UUID id,
            String name,
            String weekdays,
            LocalTime opens,
            LocalTime closes,
            java.math.BigDecimal hourlyRate) {}

    private Room assemble(RoomRow row, List<Rate> rates) {
        var days =
                Arrays.stream(row.weekdays().split(","))
                        .map(Integer::valueOf)
                        .collect(Collectors.toCollection(TreeSet::new));
        return new Room(
                row.id(), row.name(), days, row.opens(), row.closes(), row.hourlyRate(), rates);
    }

    public Room room(UUID business, UUID room) {
        var row = db.sql("select * from room where business_id=? and id=?")
                .params(business, room).query(RoomRow.class).optional().orElseThrow(StudioService::missingRoom);
        var rates = db.sql("select * from tariff where room_id=? order by weekday,starts,min_minutes")
                .param(room).query(Rate.class).list();
        return assemble(row, rates);
    }

    @Transactional(
            readOnly = true,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public com.example.booking.domain.Rental.Calendar calendar(UUID business, LocalDate date) {
        Business studio = byId(business);
        var mapper = org.springframework.jdbc.core.DataClassRowMapper.newInstance(Rate.class);
        var rates = db.sql("""
                select t.* from tariff t join room r on t.room_id=r.id
                where r.business_id=? order by t.room_id,t.weekday,t.starts,t.min_minutes
                """).param(business).query(rs -> {
                    var grouped = new HashMap<UUID, List<Rate>>();
                    while (rs.next()) {
                        grouped.computeIfAbsent(rs.getObject("room_id", UUID.class), ignored -> new ArrayList<>())
                                .add(mapper.mapRow(rs, rs.getRow()));
                    }
                    return grouped;
                });
        var rooms =
                db
                        .sql("select * from room where business_id=? order by name,id")
                        .param(business)
                        .query(RoomRow.class)
                        .list()
                        .stream()
                        .map(row -> assemble(row, rates.getOrDefault(row.id(), List.of())))
                        .toList();
        var busy =
                db.sql(
                                """
                                select room_id,starts,ends from rental_booking where business_id=? and status<>'CANCELLED'
                                and starts<? and ends>? order by starts
                                """)
                        .params(business, date.plusDays(1).atStartOfDay(), date.atStartOfDay())
                        .query(Busy.class)
                        .list();
        return new com.example.booking.domain.Rental.Calendar(studio, zone.getId(), rooms, busy);
    }
}
