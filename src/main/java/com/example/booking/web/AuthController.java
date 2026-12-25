package com.example.booking.web;

import com.example.booking.service.AuthService;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/request-code")
    public ResponseEntity<Void> requestCode(@RequestBody Dtos.RequestCodeRequest req) {
        auth.requestCode(req.phone());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/verify")
    public Dtos.VerifyResponse verify(@RequestBody Dtos.VerifyRequest req, HttpSession session) {
        AuthService.VerifyResult r = auth.verify(req.phone(), req.code());
        if (r.user() != null) {
            session.setAttribute("userId", r.user().getId());
        }
        return new Dtos.VerifyResponse(r.user() == null ? null : Dtos.of(r.user()),
                r.needsRegistration(), r.ticket().toString());
    }

    @PostMapping("/admin/register")
    public Dtos.UserView register(@RequestBody Dtos.RegisterRequest req, HttpSession session) {
        var user = auth.registerAdmin(req.firstName(), req.lastName(), req.businessName(),
                java.util.UUID.fromString(req.registrationTicket()));
        session.setAttribute("userId", user.getId());
        return Dtos.of(user);
    }
}
