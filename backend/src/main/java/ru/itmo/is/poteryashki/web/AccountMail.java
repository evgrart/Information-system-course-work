package ru.itmo.is.poteryashki.web;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ru.itmo.is.poteryashki.service.AccountService;
import ru.itmo.is.poteryashki.service.CourseQueries;

@Component
@RequiredArgsConstructor
public class AccountMail {
    private final AccountService accounts;
    private final CourseQueries queries;
    private final PrivateMailbox mailbox;

    public long register(String email, String name, String password) {
        var registration = accounts.register(email, name, password);
        confirmation(registration.userId(), email.strip(), registration.confirmationToken());
        return registration.userId();
    }

    public void resend(long user) {
        String token = accounts.resendConfirmation(user);
        confirmation(user, queries.profile(user).get("email").toString(), token);
    }

    public void requestPasswordReset(String email) {
        accounts.requestPasswordReset(email).ifPresent(token ->
                mailbox.send(queries.accountForMail(email), email.strip(), "Восстановление пароля",
                        "Установите новый пароль. Ссылка одноразовая.", "/auth/reset?token=" + token));
    }

    private void confirmation(long user, String email, String token) {
        mailbox.send(user, email, "Подтверждение почты", "Подтвердите адрес. Ссылка действует один час.",
                "/auth/confirm?token=" + token);
    }
}
