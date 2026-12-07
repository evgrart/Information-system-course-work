package ru.itmo.is.poteryashki.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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
import ru.itmo.is.poteryashki.service.AccountService;
import ru.itmo.is.poteryashki.service.AdministrationService;
import ru.itmo.is.poteryashki.service.AuctionService;
import ru.itmo.is.poteryashki.service.CourseQueries;
import ru.itmo.is.poteryashki.service.ListingService;
import ru.itmo.is.poteryashki.service.ReturnService;
import ru.itmo.is.poteryashki.web.WebIdentity;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/staff")
@RequiredArgsConstructor
@Validated
@SecurityRequirement(name = ApiConfiguration.BEARER)
class StaffApi {
    private final CourseQueries queries;
    private final AccountService accounts;
    private final ListingService listings;
    private final AdministrationService administration;
    private final ReturnService returns;
    private final AuctionService auctions;

    record Review(@NotNull Boolean approved, @NotBlank @Size(max = 4_000) String reason) {}
    record ListingReview(@NotNull Boolean approved) {}
    record Resolution(@NotNull Boolean resolved, @NotBlank @Size(max = 4_000) String reason) {}
    record Reason(@NotBlank @Size(max = 4_000) String reason) {}

    @GetMapping("/queues/{queue}")
    @Tag(name = "Модерация")
    @Operation(summary = "Получить очередь модерации",
            description = "Для следующей страницы передайте id последней записи в after.")
    List<Map<String,Object>> queue(@AuthenticationPrincipal WebIdentity moderator, @PathVariable CourseQueries.Queue queue,
                                   @RequestParam(required = false) Long after,
                                   @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return queries.queue(moderator.userId(), queue, after, limit);
    }

    @PostMapping("/profiles/{id}/review")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Tag(name = "UC-01 · Доступ")
    @Operation(summary = "Одобрить или отклонить профиль с обоснованием")
    void profile(@AuthenticationPrincipal WebIdentity moderator, @PathVariable long id, @Valid @RequestBody Review review) {
        accounts.reviewProfile(moderator.userId(), id, review.approved(), review.reason());
    }

    @PostMapping("/listings/{id}/review")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Tag(name = "UC-02 · Объявления")
    @Operation(summary = "Опубликовать объявление или вернуть его автору")
    void listing(@AuthenticationPrincipal WebIdentity moderator, @PathVariable long id,
                 @Valid @RequestBody ListingReview review) {
        listings.moderate(moderator.userId(), id, review.approved());
    }

    @GetMapping("/complaints/{id}/case")
    @Tag(name = "UC-04 · Споры")
    @Operation(summary = "Материалы открытой жалобы для независимого модератора")
    CourseQueries.CaseContext context(@AuthenticationPrincipal WebIdentity moderator, @PathVariable long id) {
        return queries.caseContext(moderator.userId(), id);
    }

    @PostMapping("/complaints/{id}/review")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Tag(name = "UC-04 · Споры")
    @Operation(summary = "Рассмотреть или отклонить жалобу с обоснованием")
    void complaint(@AuthenticationPrincipal WebIdentity moderator, @PathVariable long id,
                   @Valid @RequestBody Resolution resolution) {
        administration.reviewComplaint(moderator.userId(), id, resolution.resolved(), resolution.reason());
    }

    @PostMapping("/transfers/{id}/resolve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Tag(name = "UC-04 · Споры")
    @Operation(summary = "Завершить спорную передачу служебным решением")
    void transfer(@AuthenticationPrincipal WebIdentity moderator, @PathVariable long id, @Valid @RequestBody Reason reason) {
        returns.resolve(moderator.userId(), id, reason.reason());
    }

    @PostMapping("/users/{id}/block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Tag(name = "UC-04 · Споры")
    @Operation(summary = "Заблокировать пользователя по результатам рассмотрения")
    void block(@AuthenticationPrincipal WebIdentity moderator, @PathVariable long id, @Valid @RequestBody Reason reason) {
        administration.block(moderator.userId(), id, reason.reason());
    }

    @PostMapping("/auction-permissions/{id}/review")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Tag(name = "UC-05 · Аукционы")
    @Operation(summary = "Одобрить или отклонить допуск к аукциону")
    void permission(@AuthenticationPrincipal WebIdentity moderator, @PathVariable long id, @Valid @RequestBody Review review) {
        auctions.reviewPermission(moderator.userId(), id, review.approved(), review.reason());
    }

    @PostMapping("/auctions/{id}/close")
    @Tag(name = "UC-05 · Аукционы")
    @Operation(summary = "Завершить аукцион, срок которого истёк")
    ApiViews.AuctionResult close(@AuthenticationPrincipal WebIdentity moderator, @PathVariable long id) {
        return new ApiViews.AuctionResult(auctions.finalizeAuction(moderator.userId(), id));
    }

    @PostMapping("/auctions/{id}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Tag(name = "UC-05 · Аукционы")
    @Operation(summary = "Отменить незавершённый аукцион")
    void cancel(@AuthenticationPrincipal WebIdentity moderator, @PathVariable long id) {
        auctions.cancel(moderator.userId(), id);
    }

    @GetMapping("/audit")
    @Tag(name = "Модерация")
    @Operation(summary = "История операций")
    List<Map<String,Object>> audit(@AuthenticationPrincipal WebIdentity moderator,
                                   @RequestParam(required = false) Long before,
                                   @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return administration.audit(moderator.userId(), before, limit);
    }
}
