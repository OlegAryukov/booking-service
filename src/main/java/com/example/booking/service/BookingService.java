package com.example.booking.service;

import static org.springframework.http.HttpStatus.*;

import com.example.booking.domain.Rental.*;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.stream.Stream;

@Service
public class BookingService {
    private final JdbcClient db;
    private final Commands commands;
    private final StudioService studios;

    public BookingService(JdbcClient db, Commands commands, StudioService studios) {
        this.db = db;
        this.commands = commands;
        this.studios = studios;
    }

    @Transactional(
            readOnly = true,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public BigDecimal quote(UUID business, Interval interval) {
        var amount = Pricing.quote(studios.room(business, interval.roomId()), interval, now());
        checkAvailable(interval, null);
        return amount;
    }

    private LocalDateTime now() {
        return studios.localNow();
    }

    private void checkAvailable(Interval i, UUID except) {
        var sql =
                "select count(*) from rental_booking where room_id=? and status<>'CANCELLED' and"
                    + " starts<? and ends>?";
        var args = new ArrayList<Object>(List.of(i.roomId(), i.ends(), i.starts()));
        if (except != null) {
            sql += " and id<>?";
            args.add(except);
        }
        if (db.sql(sql).params(args).query(Long.class).single() > 0)
            throw conflict("Зал уже занят в выбранное время");
    }

    @Transactional
    public Booking create(String actor, UUID business, UUID key, Create form, boolean admin) {
        String client = actor;
        if (admin) {
            business = studios.requireOwner(actor).id();
            client = Phone.normalize(form.clientPhone());
        } else if (form.clientPhone() != null) {
            throw new ResponseStatusException(BAD_REQUEST, "Бронь клиента привязана к его сессии");
        }
        UUID tenant = business;
        String phone = client;
        Interval i = form.interval();
        return commands.run(
                actor,
                null,
                key,
                List.of("create", tenant, phone, i, Objects.toString(form.expectedAmount(), "")),
                Booking.class,
                () -> {
                    studios.lockRoom(tenant, i.roomId());
                    BigDecimal amount = Pricing.quote(studios.room(tenant, i.roomId()), i, now());
                    if (form.expectedAmount() != null
                            && amount.compareTo(form.expectedAmount()) != 0)
                        throw conflict("Цена изменилась. Рассчитайте стоимость снова");
                    checkAvailable(i, null);
                    UUID id = UUID.randomUUID();
                    db.sql(
                                    """
                                    insert into rental_booking(id,business_id,room_id,client_phone,starts,ends,amount,status)
                                    values(?,?,?,?,?,?,?,'BOOKED')
                                    """)
                            .params(id, tenant, i.roomId(), phone, i.starts(), i.ends(), amount)
                            .update();
                    return recordEvent(id, "booking.created");
                });
    }

    @Transactional(
            readOnly = true,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public BigDecimal quoteMove(String actor, UUID id, Move form) {
        UUID tenant = studios.requireOwner(actor).id();
        Booking old =
                db.sql("select * from rental_booking where business_id=? and id=?")
                        .params(tenant, id)
                        .query(Booking.class)
                        .optional()
                        .orElseThrow(
                                () -> new ResponseStatusException(NOT_FOUND, "Бронь не найдена"));
        checkMutable(old, form.revision());
        return moveAmount(old, form.interval());
    }

    private BigDecimal moveAmount(Booking old, Interval i) {
        if (old.roomId().equals(i.roomId())
                && old.starts().equals(i.starts())
                && old.ends().equals(i.ends())) return old.amount();
        BigDecimal amount = Pricing.quote(studios.room(old.businessId(), i.roomId()), i, now());
        checkAvailable(i, old.id());
        return amount;
    }

    @Transactional
    public Booking move(String actor, UUID key, UUID id, Move form) {
        UUID business = studios.requireOwner(actor).id();
        return commands.run(
                actor,
                null,
                key,
                List.of("move", id, form),
                Booking.class,
                () -> {
                    Booking old = locked(id, business, null);
                    Interval i = form.interval();
                    // При встречном переносе оба потока берут залы в одном порядке.
                    Stream.of(old.roomId(), i.roomId())
                            .distinct()
                            .sorted()
                            .forEach(room -> studios.lockRoom(business, room));
                    checkMutable(old, form.revision());
                    var amount = moveAmount(old, i);
                    if (form.expectedAmount() != null
                            && amount.compareTo(form.expectedAmount()) != 0)
                        throw conflict("Цена изменилась. Рассчитайте стоимость снова");
                    if (old.roomId().equals(i.roomId())
                            && old.starts().equals(i.starts())
                            && old.ends().equals(i.ends())) return old;
                    db.sql(
                                    "update rental_booking set"
                                        + " room_id=?,starts=?,ends=?,amount=?,revision=revision+1"
                                        + " where id=?")
                            .params(i.roomId(), i.starts(), i.ends(), amount, id)
                            .update();
                    return recordEvent(id, "booking.updated");
                });
    }

    @Transactional
    public Booking cancel(String actor, UUID key, UUID id, Change change, boolean admin) {
        UUID business = admin ? studios.requireOwner(actor).id() : null;
        return commands.run(
                actor,
                null,
                key,
                List.of(admin ? "admin.cancel" : "client.cancel", id, change),
                Booking.class,
                () ->
                        cancelLocked(
                                locked(id, business, admin ? null : actor),
                                change.revision(),
                                admin ? "ADMIN" : "CLIENT"));
    }

    @Transactional
    public Booking incoming(UUID credential, UUID event, Incoming change) {
        UUID business = integrationBusiness(credential);
        return commands.run(
                null,
                business,
                event,
                List.of("external", change),
                Booking.class,
                () -> {
                    Booking old = locked(change.bookingId(), business, null);
                    if ("CANCELLED".equals(change.status()))
                        return cancelLocked(old, change.revision(), "EXTERNAL");
                    checkMutable(old, change.revision());
                    if ("CONFIRMED".equals(old.status())) return old;
                    db.sql(
                                    "update rental_booking set"
                                        + " status='CONFIRMED',revision=revision+1 where id=?")
                            .param(old.id())
                            .update();
                    return recordEvent(old.id(), "booking.updated");
                });
    }

    public UUID integrationBusiness(UUID credential) {
        return db.sql("select id from business where integration_key=?")
                .param(credential)
                .query(UUID.class)
                .optional()
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        UNAUTHORIZED, "Недействительный ключ интеграции"));
    }

    private Booking locked(UUID id, UUID business, String client) {
        String scope = business != null ? "business_id" : "client_phone";
        return db.sql("select * from rental_booking where id=? and " + scope + "=? for update")
                .params(id, business != null ? business : client)
                .query(Booking.class)
                .optional()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Бронь не найдена"));
    }

    private Booking cancelLocked(Booking old, int revision, String by) {
        if (old.status().equals("CANCELLED")) return old;
        studios.lockRoom(old.businessId(), old.roomId());
        checkMutable(old, revision);
        db.sql(
                        """
                        update rental_booking set status='CANCELLED',cancelled_at=current_timestamp,cancelled_by=?,revision=revision+1
                        where id=?
                        """)
                .params(by, old.id())
                .update();
        return recordEvent(old.id(), "booking.cancelled");
    }

    private void checkMutable(Booking b, int revision) {
        if (b.status().equals("CANCELLED")) throw conflict("Бронь уже отменена");
        if (!b.starts().isAfter(now())) throw conflict("Время начала уже прошло");
        if (b.revision() != revision) throw conflict("Бронь изменилась. Обновите календарь");
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(CONFLICT, message);
    }

    private Booking recordEvent(UUID id, String type) {
        Booking b =
                db.sql("select * from rental_booking where id=?")
                        .param(id)
                        .query(Booking.class)
                        .single();
        var e =
                new Event(
                        UUID.randomUUID(),
                        type,
                        b.businessId(),
                        id,
                        b.roomId(),
                        b.revision(),
                        b.status(),
                        b.starts(),
                        b.ends(),
                        b.amount());
        db.sql(
                        "insert into"
                            + " delivery(id,business_id,booking_id,revision,event_type,payload)"
                            + " values(?,?,?,?,?,?)")
                .params(e.eventId(), e.businessId(), id, e.revision(), type, commands.encode(e))
                .update();
        return b;
    }

    public List<History> history(String phone) {
        var mapper = org.springframework.jdbc.core.DataClassRowMapper.newInstance(Booking.class);
        return db.sql(
                        """
                        select b.*, s.name as business_name,r.name as room_name from rental_booking b
                        join business s on b.business_id=s.id join room r on b.room_id=r.id
                        where b.client_phone=? order by b.starts desc
                        """)
                .param(phone)
                .query(
                        (rs, n) ->
                                new History(
                                        mapper.mapRow(rs, n),
                                        rs.getString("business_name"),
                                        rs.getString("room_name")))
                .list();
    }

    public List<Booking> adminDay(String phone, LocalDate date) {
        return db.sql(
                        "select * from rental_booking where business_id=? and starts>=? and"
                            + " starts<? order by starts")
                .params(
                        studios.requireOwner(phone).id(),
                        date.atStartOfDay(),
                        date.plusDays(1).atStartOfDay())
                .query(Booking.class)
                .list();
    }
}
