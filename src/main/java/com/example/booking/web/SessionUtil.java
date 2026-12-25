package com.example.booking.web;

import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class SessionUtil {

    private SessionUtil() {}

    static Long userId(HttpSession session) {
        return (Long) session.getAttribute("userId");
    }

    static Long requireUser(HttpSession session) {
        Long id = userId(session);
        if (id == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Требуется вход");
        }
        return id;
    }
}
