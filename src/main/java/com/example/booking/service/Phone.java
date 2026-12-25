package com.example.booking.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Нормализация и отображение номера телефона. Храним только цифры, форматируем при выводе. */
public final class Phone {

    private Phone() {}

    public static String normalize(String raw) {
        String digits = raw == null ? "" : raw.replaceAll("\\D", "");
        if (digits.length() < 10 || digits.length() > 15) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Некорректный номер телефона");
        }
        return digits;
    }

    public static String display(String normalized) {
        return normalized.startsWith("+") ? normalized : "+" + normalized;
    }
}
