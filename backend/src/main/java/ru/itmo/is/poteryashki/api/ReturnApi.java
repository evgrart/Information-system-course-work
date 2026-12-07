package ru.itmo.is.poteryashki.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.itmo.is.poteryashki.service.CourseQueries;
import ru.itmo.is.poteryashki.service.ReturnService;
import ru.itmo.is.poteryashki.web.WebIdentity;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Validated
@Tag(name = "UC-03 · Возврат")
@SecurityRequirement(name = ApiConfiguration.BEARER)
class ReturnApi {
    private final CourseQueries queries;
    private final ReturnService returns;

    record Evidence(@NotBlank @Size(max = 4_000) String evidence) {}
    record Message(@NotBlank @Size(max = 4_000) String body) {}

    @PostMapping("/listings/{id}/claims")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Подать заявку на находку и открыть закрытый диалог")
    ApiViews.Id claim(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id, @Valid @RequestBody Evidence request) {
        return new ApiViews.Id(returns.claim(actor.userId(), id, request.evidence()));
    }

    @GetMapping("/claims")
    @Operation(summary = "Мои заявки и передачи",
            description = "Для следующей страницы передайте id последней записи в before.")
    List<ApiViews.Claim> claims(@AuthenticationPrincipal WebIdentity actor,
                                @RequestParam(required = false) Long before,
                                @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return queries.claims(actor.userId(), before, limit).stream().map(ApiViews.Claim::from).toList();
    }

    @PostMapping("/claims/{id}/reserve")
    @Operation(summary = "Принять заявку, зарезервировать находку и вернуть номер передачи")
    ApiViews.Id reserve(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id) {
        return new ApiViews.Id(returns.reserve(actor.userId(), id));
    }

    @PostMapping("/claims/{id}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Отклонить заявку на свою находку")
    void reject(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id) {
        returns.reject(actor.userId(), id);
    }

    @PostMapping("/claims/{id}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Отозвать собственную заявку до подтверждения передачи")
    void cancel(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id) {
        returns.cancel(actor.userId(), id);
    }

    @GetMapping("/conversations/{id}")
    @Operation(summary = "Открыть закрытый диалог")
    Map<String,Object> conversation(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id) {
        return queries.conversation(actor.userId(), id);
    }

    @GetMapping("/conversations/{id}/messages")
    @Operation(summary = "Сообщения закрытого диалога",
            description = "Для следующей страницы передайте id последнего сообщения в after.")
    List<ApiViews.Message> messages(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id,
                                    @RequestParam(required = false) Long after,
                                    @RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit) {
        return returns.messages(actor.userId(), id, after, limit).stream().map(ApiViews.Message::from).toList();
    }

    @PostMapping("/conversations/{id}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Отправить сообщение участнику передачи")
    ApiViews.Id message(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id, @Valid @RequestBody Message message) {
        return new ApiViews.Id(returns.send(actor.userId(), id, message.body()));
    }

    @PostMapping("/transfers/{id}/confirm")
    @Operation(summary = "Подтвердить выдачу или получение",
            description = "completed становится true, когда обе стороны подтвердили передачу.")
    ApiViews.Confirmation confirm(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id) {
        return new ApiViews.Confirmation(returns.confirm(actor.userId(), id));
    }
}
