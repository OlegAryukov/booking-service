package com.example.booking.service;

import static org.springframework.http.HttpStatus.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

@Component
public class Commands {
    private final JdbcClient db;
    private final ObjectMapper json;

    public Commands(JdbcClient db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    public String encode(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Ошибка сериализации", e);
        }
    }

    // Сначала блокируется владелец ключа. Поэтому даже первый параллельный запрос
    // не может обойти ещё не созданную строку command_result.
    @Transactional(propagation = Propagation.MANDATORY)
    public <T> T run(
            String phone,
            UUID integration,
            UUID key,
            List<?> command,
            Class<T> type,
            Supplier<T> action) {
        String actor;
        if (integration == null) {
            db.sql("select phone from login_account where phone=? for update")
                    .param(phone)
                    .query(String.class)
                    .single();
            actor = "user/" + phone;
        } else {
            db.sql("select id from business where id=? for update")
                    .param(integration)
                    .query(UUID.class)
                    .single();
            actor = "integration/" + integration;
        }
        String request = encode(command);
        var saved =
                db.sql(
                                "select command_text, response_text from command_result where"
                                    + " actor=? and request_key=?")
                        .params(actor, key)
                        .query((rs, n) -> List.of(rs.getString(1), rs.getString(2)))
                        .optional();
        if (saved.isPresent()) {
            if (!saved.get().getFirst().equals(request)) {
                throw new ResponseStatusException(
                        CONFLICT, "Ключ уже использован для другой команды");
            }
            try {
                return json.readValue(saved.get().getLast(), type);
            } catch (JsonProcessingException e) {
                throw new IllegalStateException("Повреждён сохранённый результат", e);
            }
        }
        T result = action.get();
        db.sql(
                        "insert into command_result(actor,request_key,command_text,response_text)"
                            + " values(?,?,?,?)")
                .params(actor, key, request, encode(result))
                .update();
        return result;
    }
}
