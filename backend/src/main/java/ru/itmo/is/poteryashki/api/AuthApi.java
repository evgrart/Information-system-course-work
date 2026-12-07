package ru.itmo.is.poteryashki.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.itmo.is.poteryashki.service.AccountService;
import ru.itmo.is.poteryashki.web.AccountMail;
import ru.itmo.is.poteryashki.web.WebIdentity;
import ru.itmo.is.poteryashki.web.WebSessions;
import ru.itmo.is.poteryashki.web.WebTokens;

import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Tag(name = "UC-01 · Доступ")
class AuthApi {
    private final AccountService accounts;
    private final AccountMail mail;
    private final WebSessions sessions;
    private final WebTokens tokens;

    record Registration(@Email @NotBlank @Size(max = 254) String email,
                        @NotBlank @Size(max = 80) String displayName,
                        @NotBlank @Size(min = 12, max = 72) String password) {}
    record Credentials(@Email @NotBlank @Size(max = 254) String email, @NotBlank @Size(max = 72) String password) {}
    record Refresh(@NotBlank @Size(max = 128) String refreshToken) {}
    record EmailRequest(@Email @NotBlank @Size(max = 254) String email) {}
    record Confirmation(@NotBlank @Size(max = 128) String token) {}
    record PasswordReset(@NotBlank @Size(max = 128) String token, @NotBlank @Size(min = 12, max = 72) String password) {}
    record SessionTokens(String tokenType, String accessToken, String refreshToken, int expiresIn) {}

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Создать профиль и отправить письмо подтверждения")
    ApiViews.Id register(@Valid @RequestBody Registration request) {
        return new ApiViews.Id(mail.register(request.email(), request.displayName(), request.password()));
    }

    @PostMapping("/login")
    @Operation(summary = "Войти и получить JWT для Swagger Authorize")
    SessionTokens login(@Valid @RequestBody Credentials request) {
        try {
            return tokens(sessions.login(request.email(), request.password()));
        } catch (SecurityException failure) {
            throw new BadCredentialsException("Login failed", failure);
        }
    }

    @PostMapping("/refresh")
    @Operation(summary = "Обновить токены с ротацией refresh token")
    SessionTokens refresh(@Valid @RequestBody Refresh request) {
        try {
            return tokens(sessions.refresh(request.refreshToken()));
        } catch (NoSuchElementException | SecurityException failure) {
            throw new BadCredentialsException("Session expired", failure);
        }
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @SecurityRequirement(name = ApiConfiguration.BEARER)
    @Operation(summary = "Завершить текущую сессию")
    void logout(@AuthenticationPrincipal WebIdentity actor) {
        sessions.logout(actor);
    }

    @PostMapping("/email/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Подтвердить почту одноразовым токеном")
    void confirm(@Valid @RequestBody Confirmation request) {
        accounts.confirmEmail(request.token());
    }

    @PostMapping("/password/request")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Запросить ссылку для восстановления пароля")
    void requestReset(@Valid @RequestBody EmailRequest request) {
        mail.requestPasswordReset(request.email());
    }

    @PostMapping("/password/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Установить новый пароль и отозвать старые сессии")
    void reset(@Valid @RequestBody PasswordReset request) {
        accounts.resetPassword(request.token(), request.password());
    }

    private SessionTokens tokens(WebSessions.Issued session) {
        return new SessionTokens("Bearer", tokens.access(session.identity()), session.refreshToken(), WebTokens.ACCESS_TTL_SECONDS);
    }
}
