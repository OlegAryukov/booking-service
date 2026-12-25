package com.example.booking.web;

import static org.springframework.http.HttpStatus.UNAUTHORIZED;

import jakarta.servlet.http.HttpSession;

import org.springframework.web.server.ResponseStatusException;

final class SessionUtil {
    private SessionUtil() {}

    static String phone(HttpSession session) {
        if (session.getAttribute("phone") instanceof String phone) return phone;
        throw new ResponseStatusException(UNAUTHORIZED, "Войдите по телефону");
    }
}
