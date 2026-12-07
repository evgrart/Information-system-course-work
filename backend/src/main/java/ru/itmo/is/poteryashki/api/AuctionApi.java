package ru.itmo.is.poteryashki.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import ru.itmo.is.poteryashki.service.AuctionService;
import ru.itmo.is.poteryashki.service.CourseQueries;
import ru.itmo.is.poteryashki.web.FileUploads;
import ru.itmo.is.poteryashki.web.WebIdentity;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Validated
@Tag(name = "UC-05 · Аукционы")
@SecurityRequirement(name = ApiConfiguration.BEARER)
class AuctionApi {
    private final CourseQueries queries;
    private final AuctionService auctions;
    private final FileUploads uploads;

    record AuctionDraft(@Positive long listingId, @Positive long permissionId,
                        @NotNull OffsetDateTime startsAt, @NotNull OffsetDateTime endsAt,
                        @NotNull @Positive BigDecimal startPrice, @NotNull @Positive BigDecimal bidStep) {}
    record Bid(@NotNull @Positive BigDecimal amount, @NotNull UUID requestKey) {}

    @GetMapping("/auctions")
    @Operation(summary = "Просмотреть аукционы",
            description = "Для следующей страницы передайте id последней записи в before.")
    List<ApiViews.Auction> auctions(@AuthenticationPrincipal WebIdentity actor,
                                    @RequestParam(required = false) Long before,
                                    @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return queries.auctions(actor.userId(), before, limit).stream().map(ApiViews.Auction::from).toList();
    }

    @GetMapping("/auctions/{id}")
    @Operation(summary = "Открыть лот, текущую цену и результат")
    ApiViews.Auction auction(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id) {
        return ApiViews.Auction.from(queries.auction(actor.userId(), id));
    }

    @GetMapping("/auction-permissions")
    @Operation(summary = "Мои заявки на допуск к продаже")
    List<Map<String,Object>> permissions(@AuthenticationPrincipal WebIdentity actor) {
        return queries.permissions(actor.userId());
    }

    @PostMapping(path = "/auction-permissions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Запросить допуск и загрузить подтверждающий документ")
    ApiViews.Id request(@AuthenticationPrincipal WebIdentity actor, @RequestParam @Positive long listingId,
                        @RequestParam @Pattern(regexp = "six_months|other_title") String basis,
                        @RequestPart MultipartFile file) throws IOException {
        return new ApiViews.Id(uploads.permission(actor.userId(), listingId, basis, file));
    }

    @PostMapping("/auctions")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Запланировать аукцион по действующему допуску")
    ApiViews.Id create(@AuthenticationPrincipal WebIdentity actor, @Valid @RequestBody AuctionDraft draft) {
        return new ApiViews.Id(auctions.create(actor.userId(), draft.listingId(), draft.permissionId(),
                draft.startsAt(), draft.endsAt(), draft.startPrice(), draft.bidStep()));
    }

    @PostMapping("/auctions/{id}/bids")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Сделать ставку с ключом идемпотентности")
    ApiViews.Id bid(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id, @Valid @RequestBody Bid bid) {
        return new ApiViews.Id(auctions.bid(actor.userId(), id, bid.amount(), bid.requestKey()));
    }
}
