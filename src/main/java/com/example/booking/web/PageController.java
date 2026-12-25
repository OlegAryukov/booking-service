package com.example.booking.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class PageController {

    @GetMapping("/")
    public String index() {
        return "index";
    }

    @GetMapping("/admin")
    public String admin() {
        return "admin";
    }

    @GetMapping("/c/{token}")
    public String calendar() {
        return "calendar";
    }

    @GetMapping("/me")
    public String me() {
        return "me";
    }

    @GetMapping("/mock")
    public String mock() {
        return "mock";
    }
}
