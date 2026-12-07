package ru.itmo.is.poteryashki.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import ru.itmo.is.poteryashki.service.CourseQueries;
import ru.itmo.is.poteryashki.service.ListingService;
import ru.itmo.is.poteryashki.web.FileUploads;
import ru.itmo.is.poteryashki.web.WebIdentity;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Validated
@Tag(name = "UC-02 · Объявления")
@SecurityRequirement(name = ApiConfiguration.BEARER)
class ListingApi {
    private final ListingService listings;
    private final CourseQueries queries;
    private final FileUploads uploads;

    record Attribute(@NotBlank @Size(max = 80) String name, @NotBlank @Size(max = 4_000) String value) {}

    @GetMapping("/categories")
    @Operation(summary = "Справочник категорий")
    List<Map<String,Object>> categories() {
        return queries.categories();
    }

    @GetMapping("/locations")
    @Operation(summary = "Справочник мест")
    List<Map<String,Object>> locations() {
        return queries.locations();
    }

    @GetMapping("/organizations")
    @Operation(summary = "Официальные контакты и порядок обращения к хранителю")
    @SecurityRequirements
    List<Map<String,Object>> organizations() {
        return queries.metro();
    }

    @GetMapping("/listings")
    @Operation(summary = "Найти объявления по тексту, виду, категории, месту и периоду",
            description = "Для следующей страницы передайте id последней записи в before.")
    List<ApiViews.Listing> search(
            @AuthenticationPrincipal WebIdentity actor,
            @RequestParam(required = false) @Size(max = 200) String text,
            @RequestParam(required = false) @Pattern(regexp = "lost|found") String kind,
            @RequestParam(required = false) Long category,
            @RequestParam(required = false) Long location,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(required = false) Long before,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit,
            @RequestParam(defaultValue = "published") @Pattern(regexp = "all|published|reserved|returned|auctioned") String state
    ) {
        var result = "published".equals(state)
                ? listings.search(actor.userId(), text, kind, category, location, from, to, before, limit)
                : listings.searchByState(actor.userId(), text, kind, category, location, from, to, before, limit,
                                         "all".equals(state) ? null : state);
        return result.stream().map(ApiViews.Listing::from).toList();
    }

    @GetMapping("/listings/{id}")
    @Operation(summary = "Открыть доступную карточку объявления")
    Map<String,Object> detail(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id) {
        return listings.detail(actor.userId(), id);
    }

    @GetMapping("/account/listings")
    @Operation(summary = "Мои объявления, включая черновики")
    List<Map<String,Object>> own(@AuthenticationPrincipal WebIdentity actor,
                                 @RequestParam(required = false) Long before,
                                 @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return queries.ownListings(actor.userId(), before, limit);
    }

    @GetMapping("/account/listings/{id}")
    @Operation(summary = "Открыть своё объявление для редактирования")
    Map<String,Object> owned(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id) {
        return queries.ownedListing(actor.userId(), id);
    }

    @PostMapping("/listings")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Сохранить черновик находки или пропажи")
    ApiViews.Id create(@AuthenticationPrincipal WebIdentity actor, @Valid @RequestBody ListingService.Draft draft) {
        return new ApiViews.Id(listings.create(actor.userId(), draft));
    }

    @PutMapping("/listings/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Изменить объявление")
    void edit(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id, @Valid @RequestBody ListingService.Draft draft) {
        listings.edit(actor.userId(), id, draft);
    }

    @PostMapping("/listings/{id}/submit")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Отправить объявление на модерацию")
    void submit(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id) {
        listings.submit(actor.userId(), id);
    }

    @PostMapping("/listings/{id}/archive")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Архивировать своё объявление")
    void archive(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id) {
        listings.archive(actor.userId(), id);
    }

    @GetMapping("/listings/{id}/attributes")
    @Operation(summary = "Прочитать закрытые приметы своего объявления")
    List<Map<String,Object>> attributes(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id) {
        return listings.privateAttributes(actor.userId(), id);
    }

    @PutMapping("/listings/{id}/attributes")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Сохранить закрытую примету")
    void attribute(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id, @Valid @RequestBody Attribute attribute) {
        listings.putPrivateAttribute(actor.userId(), id, attribute.name(), attribute.value());
    }

    @GetMapping("/listings/{id}/photos")
    @Operation(summary = "Список фотографий доступного объявления")
    List<Map<String,Object>> photos(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id) {
        return queries.photos(actor.userId(), id);
    }

    @PostMapping(path = "/listings/{id}/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Добавить фотографию JPEG или PNG до 5 МиБ")
    ApiViews.Id photo(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id,
                      @RequestPart MultipartFile file, @RequestParam @Min(1) @Max(5) int position) throws IOException {
        return new ApiViews.Id(uploads.photo(actor.userId(), id, file, position));
    }
}
