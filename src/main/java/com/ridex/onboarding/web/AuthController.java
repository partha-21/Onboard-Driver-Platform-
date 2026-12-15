package com.ridex.onboarding.web;

import com.ridex.onboarding.application.auth.AccountRole;
import com.ridex.onboarding.application.auth.AuthResponse;
import com.ridex.onboarding.application.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Sign-up, sign-in, session lookup, and sign-out endpoints backed by the auth database. */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    public record SignUpRequest(@NotBlank String fullName, @NotBlank String email,
                                String phone, @NotBlank String password, AccountRole role) { }

    public record LoginRequest(@NotBlank String email, @NotBlank String password) { }

    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse signup(@Valid @RequestBody SignUpRequest r) {
        return auth.signup(r.fullName(), r.email(), r.phone(), r.password(), r.role());
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest r) {
        return auth.login(r.email(), r.password());
    }

    @GetMapping("/me")
    public AuthResponse me(@RequestHeader(value = "Authorization", required = false) String authHeader,
                           @RequestHeader(value = "X-Auth-Token", required = false) String tokenHeader) {
        return auth.authenticate(extractToken(authHeader, tokenHeader));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@RequestHeader(value = "Authorization", required = false) String authHeader,
                       @RequestHeader(value = "X-Auth-Token", required = false) String tokenHeader) {
        auth.logout(extractToken(authHeader, tokenHeader));
    }

    private static String extractToken(String authHeader, String tokenHeader) {
        if (authHeader != null && authHeader.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return authHeader.substring(7).trim();
        }
        return tokenHeader;
    }
}
