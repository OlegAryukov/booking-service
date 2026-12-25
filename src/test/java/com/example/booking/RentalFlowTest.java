package com.example.booking;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.example.booking.domain.Rental.*;
import com.example.booking.service.WebhookService;
import com.fasterxml.jackson.databind.*;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.*;

import java.math.BigDecimal;
import java.net.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.IntFunction;

@SpringBootTest
@AutoConfigureMockMvc
class RentalFlowTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcClient db;
    MockHttpSession owner, client, other;
    UUID business, room, second, secret;
    final LocalDate day = LocalDate.now(ZoneId.of("Europe/Moscow")).plusDays(2);
    final String clientPhone = "79990000002";

    @BeforeEach
    void setup() throws Exception {
        for (String t :
                List.of(
                        "mock_receipt",
                        "delivery",
                        "command_result",
                        "rental_booking",
                        "tariff",
                        "room",
                        "business",
                        "login_account")) db.sql("delete from " + t).update();
        owner = login("79990000001");
        client = login(clientPhone);
        other = login("79990000003");
        business =
                id(
                        ok(
                                call(
                                        "POST",
                                        "/api/admin/business",
                                        owner,
                                        UUID.randomUUID(),
                                        Map.of("name", "Студия")),
                                201));
        room = addRoom("Синий");
        second = addRoom("Зелёный");
        secret =
                UUID.fromString(
                        ok(call("GET", "/api/admin/integration", owner, null, null), 200)
                                .get("integrationKey")
                                .asText());
    }

    UUID addRoom(String name) throws Exception {
        return id(
                ok(
                        call(
                                "POST",
                                "/api/admin/rooms",
                                owner,
                                UUID.randomUUID(),
                                roomForm(name, 1000)),
                        201));
    }

    RoomInput roomForm(String name, int base) {
        return new RoomInput(
                name,
                Set.of(1, 2, 3, 4, 5, 6, 7),
                LocalTime.of(9, 0),
                LocalTime.of(23, 0),
                BigDecimal.valueOf(base),
                List.of(
                        new Rate(
                                day.getDayOfWeek().getValue(),
                                LocalTime.of(18, 0),
                                LocalTime.of(23, 0),
                                1,
                                BigDecimal.valueOf(1500)),
                        new Rate(
                                day.getDayOfWeek().getValue(),
                                LocalTime.of(18, 0),
                                LocalTime.of(23, 0),
                                120,
                                BigDecimal.valueOf(1200))));
    }

    record Reply(int status, String body) {}

    Reply call(String method, String path, MockHttpSession session, UUID key, Object form)
            throws Exception {
        var req = request(HttpMethod.valueOf(method), path);
        if (session != null) req.session(session);
        if (key != null) req.header("Idempotency-Key", key);
        if (form != null) req.contentType("application/json").content(json.writeValueAsBytes(form));
        var res = mvc.perform(req).andReturn().getResponse();
        return new Reply(
                res.getStatus(), res.getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }

    JsonNode ok(Reply reply, int status) throws Exception {
        assertEquals(status, reply.status(), reply.body());
        return json.readTree(reply.body());
    }

    UUID id(JsonNode n) {
        return UUID.fromString(n.get("id").asText());
    }

    MockHttpSession login(String phone) throws Exception {
        MockHttpSession session = new MockHttpSession();
        assertEquals(
                204,
                call("POST", "/api/auth/request-code", session, null, Map.of("phone", phone))
                        .status());
        assertEquals(
                204,
                call(
                                "POST",
                                "/api/auth/verify",
                                session,
                                null,
                                Map.of("phone", phone, "code", "0000"))
                        .status());
        return session;
    }

    String cal() {
        return "/api/public/calendars/" + business;
    }

    Interval interval(UUID r, String a, String b) {
        return new Interval(r, day.atTime(LocalTime.parse(a)), day.atTime(LocalTime.parse(b)));
    }

    Interval evening() {
        return interval(room, "17:30", "19:00");
    }

    Reply book(MockHttpSession actor, UUID key, Interval i) throws Exception {
        return call("POST", cal() + "/bookings", actor, key, new Create(i, null, null));
    }

    String cancel(UUID id) {
        return "/api/bookings/" + id + "/cancel";
    }

    int count(String table) {
        return db.sql("select count(*) from " + table).query(Integer.class).single();
    }

    @Test
    void priceCalendarConflictAndSnapshot() throws Exception {
        assertEquals(2000, ok(call("POST", cal() + "/quote", null, null, evening()), 200).asInt());
        assertEquals(
                2200,
                ok(
                                call(
                                        "POST",
                                        cal() + "/quote",
                                        null,
                                        null,
                                        interval(room, "17:00", "19:00")),
                                200)
                        .asInt());
        var b = ok(book(client, UUID.randomUUID(), evening()), 201);
        assertEquals(2000, b.get("amount").asInt());
        assertEquals(
                409, book(other, UUID.randomUUID(), interval(room, "18:45", "19:15")).status());
        ok(book(other, UUID.randomUUID(), interval(room, "19:00", "20:00")), 201);
        ok(book(other, UUID.randomUUID(), interval(second, "17:30", "19:00")), 201);
        var calendar = ok(call("GET", cal() + "?date=" + day, null, null, null), 200);
        assertEquals(3, calendar.get("busy").size());
        assertFalse(calendar.toString().contains(clientPhone));
        ok(
                call(
                        "PUT",
                        "/api/admin/rooms/" + room,
                        owner,
                        UUID.randomUUID(),
                        roomForm("Синий", 1800)),
                200);
        assertEquals(
                2000,
                ok(call("GET", "/api/me/bookings", client, null, null), 200)
                        .get(0)
                        .get("booking")
                        .get("amount")
                        .asInt());
        assertEquals(
                409,
                call(
                                "POST",
                                cal() + "/bookings",
                                client,
                                UUID.randomUUID(),
                                new Create(
                                        interval(room, "10:00", "11:00"),
                                        null,
                                        BigDecimal.valueOf(1000)))
                        .status());
    }

    @Test
    void replayIsAtomicAndReturnsOriginalResponseEvenAfterCancellation() throws Exception {
        UUID key = UUID.randomUUID();
        var results = race(12, i -> unchecked(() -> book(client, key, evening())));
        var first = ok(results.getFirst(), 201);
        for (Reply r : results) assertEquals(first, ok(r, 201));
        assertEquals(1, count("delivery"));
        assertEquals(1, count("rental_booking"));
        var id = id(first);
        assertEquals(409, book(client, key, interval(second, "17:30", "19:00")).status());
        UUID ck = UUID.randomUUID();
        var cancelled = ok(call("POST", cancel(id), client, ck, new Change(1)), 200);
        assertEquals(
                ZoneOffset.UTC,
                OffsetDateTime.parse(cancelled.get("cancelledAt").asText()).getOffset());
        assertEquals(cancelled, ok(call("POST", cancel(id), client, ck, new Change(1)), 200));
        assertEquals(first, ok(book(client, key, evening()), 201));
        assertEquals("CANCELLED", cancelled.get("status").asText());
        assertEquals(2, count("delivery"));
        ok(book(other, UUID.randomUUID(), evening()), 201);
    }

    @Test
    void independentClientsRaceForOverlappingIntervals() throws Exception {
        List<MockHttpSession> actors = new ArrayList<>();
        for (int i = 0; i < 12; i++) actors.add(login("799900100" + String.format("%02d", i)));
        var replies =
                race(
                        actors.size(),
                        i ->
                                unchecked(
                                        () ->
                                                book(
                                                        actors.get(i),
                                                        UUID.randomUUID(),
                                                        i % 2 == 0
                                                                ? evening()
                                                                : interval(
                                                                        room, "18:30", "19:30"))));
        assertEquals(1, replies.stream().filter(r -> r.status() == 201).count());
        assertEquals(11, replies.stream().filter(r -> r.status() == 409).count());
        assertEquals(1, count("delivery"));
    }

    @Test
    void failedMoveKeepsOriginalAndStaleOrForeignCancellationCannotChangeIt() throws Exception {
        var id = id(ok(book(client, UUID.randomUUID(), evening()), 201));
        ok(book(other, UUID.randomUUID(), interval(second, "17:30", "19:00")), 201);
        String url = "/api/admin/bookings/" + id;
        assertEquals(2000, ok(call("POST", url + "/quote", owner, null,
                new Move(evening(), 1, null)), 200).asInt());
        assertEquals(
                409,
                call(
                                "PUT",
                                url,
                                owner,
                                UUID.randomUUID(),
                                new Move(interval(second, "18:30", "19:30"), 1, null))
                        .status());
        assertEquals(409, book(other, UUID.randomUUID(), evening()).status());
        var target = interval(second, "19:00", "20:00");
        var moveKey = UUID.randomUUID();
        var move = new Move(target, 1, BigDecimal.valueOf(1500));
        var moved = ok(call("PUT", url, owner, moveKey, move), 200);
        assertEquals(moved, ok(call("PUT", url, owner, moveKey, move), 200));
        assertEquals(2, moved.get("revision").asInt());
        assertEquals(
                409, call("POST", cancel(id), client, UUID.randomUUID(), new Change(1)).status());
        assertEquals(
                404, call("POST", cancel(id), other, UUID.randomUUID(), new Change(2)).status());
        ok(book(other, UUID.randomUUID(), evening()), 201);
        UUID key = UUID.randomUUID();
        var cancels =
                race(
                        2,
                        i ->
                                unchecked(
                                        () ->
                                                i == 0
                                                        ? call(
                                                                "POST",
                                                                url + "/cancel",
                                                                owner,
                                                                key,
                                                                new Change(2))
                                                        : call(
                                                                "POST",
                                                                cancel(id),
                                                                client,
                                                                UUID.randomUUID(),
                                                                new Change(2))));
        assertEquals(ok(cancels.get(0), 200), ok(cancels.get(1), 200));
        assertEquals(
                1,
                db.sql(
                                "select count(*) from delivery where booking_id=? and"
                                    + " event_type='booking.cancelled'")
                        .param(id)
                        .query(Integer.class)
                        .single());
        assertEquals(
                "CANCELLED",
                ok(call("GET", "/api/me/bookings", client, null, null), 200)
                        .get(0)
                        .get("booking")
                        .get("status")
                        .asText());
    }

    @Test
    void simultaneousMoveAndCancelCannotBothApplyTheSameRevision() throws Exception {
        UUID id = id(ok(book(client, UUID.randomUUID(), evening()), 201));
        var target = interval(second, "16:00", "17:00");
        var replies =
                race(
                        2,
                        index ->
                                unchecked(
                                        () ->
                                                index == 0
                                                        ? call(
                                                                "PUT",
                                                                "/api/admin/bookings/" + id,
                                                                owner,
                                                                UUID.randomUUID(),
                                                                new Move(target, 1, null))
                                                        : call(
                                                                "POST",
                                                                cancel(id),
                                                                client,
                                                                UUID.randomUUID(),
                                                                new Change(1))));
        assertEquals(1, replies.stream().filter(r -> r.status() == 200).count());
        assertEquals(1, replies.stream().filter(r -> r.status() == 409).count());
        assertEquals(2, count("delivery"));
        assertEquals(
                2,
                db.sql("select revision from rental_booking where id=?")
                        .param(id)
                        .query(Integer.class)
                        .single());
    }

    @Test
    void oneClientSeesBookingsFromTwoBusinessesAndOwnersHaveSeparateCalendars() throws Exception {
        ok(book(client, UUID.randomUUID(), evening()), 201);
        var tenant =
                id(
                        ok(
                                call(
                                        "POST",
                                        "/api/admin/business",
                                        other,
                                        UUID.randomUUID(),
                                        Map.of("name", "Вторая студия")),
                                201));
        var another =
                id(
                        ok(
                                call(
                                        "POST",
                                        "/api/admin/rooms",
                                        other,
                                        UUID.randomUUID(),
                                        roomForm("Малый", 900)),
                                201));
        var draft = new Create(interval(another, "10:00", "11:30"), clientPhone, null);
        var key = UUID.randomUUID();
        var byAdmin = ok(call("POST", "/api/admin/bookings", other, key, draft), 201);
        assertEquals(byAdmin, ok(call("POST", "/api/admin/bookings", other, key, draft), 201));
        assertEquals(2, ok(call("GET", "/api/me/bookings", client, null, null), 200).size());
        assertEquals(
                1,
                ok(call("GET", "/api/admin/bookings?date=" + day, owner, null, null), 200).size());
        assertEquals(
                1,
                ok(call("GET", "/api/admin/bookings?date=" + day, other, null, null), 200).size());
        assertEquals(tenant.toString(), byAdmin.get("businessId").asText());
        assertEquals(404, book(client, UUID.randomUUID(), draft.interval()).status());
        var changed =
                new RoomInput(
                        "Малый",
                        Set.of(1),
                        LocalTime.of(9, 0),
                        LocalTime.of(10, 0),
                        BigDecimal.TEN,
                        List.of());
        ok(call("PUT", "/api/admin/rooms/" + another, other, UUID.randomUUID(), changed), 200);
        ok(
                call(
                        "POST",
                        "/api/admin/bookings/" + id(byAdmin) + "/cancel",
                        other,
                        UUID.randomUUID(),
                        new Change(1)),
                200);
        assertEquals(2, ok(call("GET", "/api/me/bookings", client, null, null), 200).size());
    }

    @Test
    void startedBookingsAndClosedHoursAreRejected() throws Exception {
        assertEquals(
                409, book(client, UUID.randomUUID(), interval(room, "08:00", "10:00")).status());
        var id = id(ok(book(client, UUID.randomUUID(), evening()), 201));
        db.sql("update rental_booking set starts=?,ends=? where id=?")
                .params(day.minusDays(3).atTime(10, 0), day.minusDays(3).atTime(11, 0), id)
                .update();
        assertEquals(
                409, call("POST", cancel(id), client, UUID.randomUUID(), new Change(1)).status());
        assertEquals(
                409,
                call(
                                "POST",
                                "/api/admin/bookings/" + id + "/cancel",
                                owner,
                                UUID.randomUUID(),
                                new Change(1))
                        .status());
        assertEquals(
                409,
                call(
                                "PUT",
                                "/api/admin/bookings/" + id,
                                owner,
                                UUID.randomUUID(),
                                new Move(evening(), 1, null))
                        .status());
        assertEquals(1, count("delivery"));
    }

    Reply external(UUID key, UUID event, Incoming form) throws Exception {
        var res =
                mvc.perform(
                                request(HttpMethod.POST, "/api/integrations/events")
                                        .header("X-Integration-Key", key)
                                        .header("X-Event-Id", event)
                                        .contentType("application/json")
                                        .content(json.writeValueAsBytes(form)))
                        .andReturn()
                        .getResponse();
        return new Reply(res.getStatus(), res.getContentAsString());
    }

    @Test
    void incomingDeliveryIsScopedAndDeduplicatedAcrossRetries() throws Exception {
        UUID id = id(ok(book(client, UUID.randomUUID(), evening()), 201)),
                event = UUID.randomUUID();
        var confirmed = new Incoming(id, "CONFIRMED", 1);
        assertEquals(401, external(UUID.randomUUID(), event, confirmed).status());
        var b = ok(external(secret, event, confirmed), 200);
        assertEquals("CONFIRMED", b.get("status").asText());
        var cancel = new Incoming(id, "CANCELLED", 2);
        assertEquals(409, external(secret, event, cancel).status());
        UUID secondEvent = UUID.randomUUID();
        var results = race(6, i -> unchecked(() -> external(secret, secondEvent, cancel)));
        for (Reply r : results) assertEquals("EXTERNAL", ok(r, 200).get("cancelledBy").asText());
        assertEquals(b, ok(external(secret, event, confirmed), 200));
        assertEquals(3, count("delivery"));

        ok(
                call(
                        "POST",
                        "/api/admin/business",
                        other,
                        UUID.randomUUID(),
                        Map.of("name", "Другая студия")),
                201);
        UUID otherKey =
                UUID.fromString(
                        ok(call("GET", "/api/admin/integration", other, null, null), 200)
                                .get("integrationKey")
                                .asText());
        assertEquals(404, external(otherKey, UUID.randomUUID(), cancel).status());
        assertEquals(
                404,
                call(
                                "POST",
                                "/api/admin/bookings/" + id + "/cancel",
                                other,
                                UUID.randomUUID(),
                                new Change(2))
                        .status());
        assertEquals(
                0,
                ok(call("GET", "/api/admin/integration", other, null, null), 200)
                        .get("deliveries")
                        .size());
    }

    @Test
    void outboxHandlesHttp500AndReceiverStoresOnlyOneReceipt() throws Exception {
        ok(book(client, UUID.randomUUID(), evening()), 201);
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/",
                exchange -> {
                    exchange.sendResponseHeaders(500, -1);
                    exchange.close();
                });
        server.start();
        try {
            var sender =
                    new WebhookService(
                            db, new URI("http://127.0.0.1:" + server.getAddress().getPort()), true);
            for (int i = 0; i < 5; i++) {
                db.sql("update delivery set next_at=current_timestamp").update();
                sender.deliverBatch();
            }
            assertEquals(
                    "FAILED", db.sql("select status from delivery").query(String.class).single());
            assertEquals(5, db.sql("select attempts from delivery").query(Integer.class).single());
        } finally {
            server.stop(0);
        }
        String payload = db.sql("select payload from delivery").query(String.class).single();
        for (int i = 0; i < 2; i++) {
            var res =
                    mvc.perform(
                                    request(HttpMethod.POST, "/api/mock/webhook")
                                            .header("X-Integration-Key", secret)
                                            .header(
                                                    "X-Event-Id",
                                                    json.readTree(payload).get("eventId").asText())
                                            .contentType("application/json")
                                            .content(payload))
                            .andReturn()
                            .getResponse();
            assertEquals(204, res.getStatus());
        }
        assertEquals(1, count("mock_receipt"));
    }

    static <T> T unchecked(Callable<T> work) {
        try {
            return work.call();
        } catch (Exception e) {
            throw new CompletionException(e);
        }
    }

    static <T> List<T> race(int n, IntFunction<T> task) throws Exception {
        var start = new CyclicBarrier(n);
        try (var pool = Executors.newFixedThreadPool(n)) {
            var futures = new ArrayList<Future<T>>();
            for (int i = 0; i < n; i++) {
                int index = i;
                futures.add(
                        pool.submit(
                                () -> {
                                    start.await(10, TimeUnit.SECONDS);
                                    return task.apply(index);
                                }));
            }
            var results = new ArrayList<T>();
            for (var f : futures) results.add(f.get(20, TimeUnit.SECONDS));
            return results;
        }
    }
}
