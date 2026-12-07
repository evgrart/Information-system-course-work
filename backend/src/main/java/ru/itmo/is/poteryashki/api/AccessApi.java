package ru.itmo.is.poteryashki.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.itmo.is.poteryashki.service.AccountService;
import ru.itmo.is.poteryashki.service.AdministrationService;
import ru.itmo.is.poteryashki.service.CourseQueries;
import ru.itmo.is.poteryashki.service.SubscriptionService;
import ru.itmo.is.poteryashki.web.AccountMail;
import ru.itmo.is.poteryashki.web.PrivateMailbox;
import ru.itmo.is.poteryashki.web.WebIdentity;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@SecurityRequirement(name = ApiConfiguration.BEARER)
@Tag(name = "UC-01 · Доступ")
class AccessApi {
    private final AccountService accounts;
    private final AccountMail mail;
    private final PrivateMailbox mailbox;
    private final SubscriptionService subscriptions;
    private final AdministrationService administration;
    private final CourseQueries queries;

    @Value("${app.demo-payments}")
    private boolean demoPayments;

    record Profile(@Size(max = 80) String displayName) {}
    record Order(@Positive long tariffId, @NotNull UUID requestKey) {}
    record Payment(@NotNull UUID eventId) {}

    @GetMapping("/account")
    @Operation(summary = "Мой профиль, статус проверки и срок подписки")
    ApiViews.Account account(@AuthenticationPrincipal WebIdentity actor) {
        return ApiViews.Account.from(queries.profile(actor.userId()));
    }

    @GetMapping("/account/mail")
    @Operation(summary = "Открыть свой учебный почтовый ящик")
    List<PrivateMailbox.Letter> letters(@AuthenticationPrincipal WebIdentity actor) {
        return mailbox.letters(actor.userId());
    }

    @PostMapping("/account/email/resend")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Запросить новую ссылку подтверждения")
    void resend(@AuthenticationPrincipal WebIdentity actor) {
        mail.resend(actor.userId());
    }

    @PostMapping("/account/verification")
    @Operation(summary = "Подать профиль на проверку или узнать номер открытой заявки")
    ApiViews.Id review(@AuthenticationPrincipal WebIdentity actor, @Valid @RequestBody(required = false) Profile profile) {
        return new ApiViews.Id(accounts.submitProfile(actor.userId(), profile == null ? null : profile.displayName()));
    }

    @GetMapping("/subscriptions/tariffs")
    @Operation(summary = "Действующие тарифы")
    List<Map<String,Object>> tariffs() {
        return queries.tariffs();
    }

    @GetMapping("/subscriptions/periods")
    @Operation(summary = "Мои периоды подписки")
    List<Map<String,Object>> periods(@AuthenticationPrincipal WebIdentity actor) {
        return subscriptions.periods(actor.userId());
    }

    @GetMapping("/subscriptions/orders")
    @Operation(summary = "Мои заказы")
    List<Map<String,Object>> orders(@AuthenticationPrincipal WebIdentity actor) {
        return queries.orders(actor.userId());
    }

    @PostMapping("/subscriptions/orders")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Создать заказ с ключом идемпотентности")
    ApiViews.Id order(@AuthenticationPrincipal WebIdentity actor, @Valid @RequestBody Order request) {
        return new ApiViews.Id(subscriptions.createOrder(actor.userId(), request.tariffId(), request.requestKey()));
    }

    @PostMapping("/subscriptions/orders/{id}/pay")
    @Operation(summary = "Учесть учебную оплату и вернуть номер оплаченного периода")
    ApiViews.Id pay(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id, @Valid @RequestBody Payment payment) {
        if (!demoPayments) throw new SecurityException("Demo payments disabled");
        return new ApiViews.Id(subscriptions.payDemo(actor.userId(), id, payment.eventId()));
    }

    @PostMapping("/subscriptions/orders/{id}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Отменить свой неоплаченный заказ")
    void cancel(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id) {
        subscriptions.cancelOrder(actor.userId(), id);
    }

    @GetMapping("/notifications")
    @Operation(summary = "Мои уведомления")
    List<Map<String,Object>> notifications(@AuthenticationPrincipal WebIdentity actor) {
        return administration.notifications(actor.userId());
    }

    @PostMapping("/notifications/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Отметить уведомление прочитанным")
    void read(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id) {
        administration.markRead(actor.userId(), id);
    }
}
