package com.example.booking.service;

import static org.springframework.http.HttpStatus.BAD_REQUEST;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;

@Service
public class AuthService {
    private final JdbcClient db;

    public AuthService(JdbcClient db) {
        this.db = db;
    }

    @Transactional
    public void requestCode(String rawPhone) {
        db.sql("merge into login_account(phone,code_until) key(phone) values(?,?)")
                .params(Phone.normalize(rawPhone), OffsetDateTime.now().plusMinutes(5))
                .update();
    }

    @Transactional
    public String verify(String rawPhone, String code) {
        String phone = Phone.normalize(rawPhone);
        if (!"0000".equals(code)
                || db.sql(
                                        """
                                        update login_account set code_until=null where phone=? and code_until>current_timestamp
                                        """)
                                .param(phone)
                                .update()
                        != 1) {
            throw new ResponseStatusException(BAD_REQUEST, "Запросите новый код подтверждения");
        }
        return phone;
    }
}
