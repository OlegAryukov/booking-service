package com.example.booking.web;

import com.example.booking.service.AuthService;

import jakarta.servlet.http.*;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    public record Credentials(String phone, String code) {}

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/request-code")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void request(@RequestBody Credentials form) {
        auth.requestCode(form.phone());
    }

    @PostMapping("/verify")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verify(@RequestBody Credentials form, HttpServletRequest request) {
        String phone = auth.verify(form.phone(), form.code());
        HttpSession session = request.getSession();
        request.changeSessionId();
        session.setAttribute("phone", phone);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpSession session) {
        session.invalidate();
    }
}
