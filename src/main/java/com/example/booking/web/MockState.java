package com.example.booking.web;

import org.springframework.stereotype.Component;

/** Переключаемое поведение локальной имитации внешней системы. */
@Component
public class MockState {
    private volatile String mode = "ok"; // ok | fail | timeout

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }
}
