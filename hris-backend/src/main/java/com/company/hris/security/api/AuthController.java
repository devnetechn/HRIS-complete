package com.company.hris.security.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.company.hris.common.web.ClientInfo;
import com.company.hris.contracts.auth.ChangePasswordRequest;
import com.company.hris.contracts.auth.CurrentUserResponse;
import com.company.hris.contracts.auth.LoginRequest;
import com.company.hris.contracts.auth.LoginResponse;
import com.company.hris.security.application.AuthenticatedUser;
import com.company.hris.security.application.AuthenticationService;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthenticationService authenticationService;

    public AuthController(AuthenticationService authenticationService) {
        this.authenticationService = authenticationService;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        return authenticationService.login(request.username(), request.password(), ClientInfo.from(http));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal AuthenticatedUser principal, HttpServletRequest http) {
        authenticationService.logout(principal, ClientInfo.from(http));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public CurrentUserResponse me(@AuthenticationPrincipal AuthenticatedUser principal) {
        return principal.toResponse();
    }

    @PostMapping("/change-password")
    public ResponseEntity<Void> changePassword(@AuthenticationPrincipal AuthenticatedUser principal,
                                               @Valid @RequestBody ChangePasswordRequest request,
                                               HttpServletRequest http) {
        authenticationService.changePassword(principal, request.currentPassword(), request.newPassword(),
                ClientInfo.from(http));
        return ResponseEntity.noContent().build();
    }
}
