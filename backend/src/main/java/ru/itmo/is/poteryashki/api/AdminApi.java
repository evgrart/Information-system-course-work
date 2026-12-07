package ru.itmo.is.poteryashki.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.itmo.is.poteryashki.service.AdministrationService;
import ru.itmo.is.poteryashki.service.CourseQueries;
import ru.itmo.is.poteryashki.web.WebIdentity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@Validated
@Tag(name = "Администрирование")
@SecurityRequirement(name = ApiConfiguration.BEARER)
class AdminApi {
    private final CourseQueries queries;
    private final AdministrationService administration;

    record Organization(@NotBlank @Size(max = 40) String phone,
                        String address, @NotBlank String instructions,
                        @NotBlank @Pattern(regexp = "https://.+") String sourceUrl, @NotNull LocalDate verifiedOn) {}
    record RoleChange(@NotNull @Pattern(regexp = "user|moderator|admin") String role,
                      @NotNull Boolean grant, @NotBlank @Size(max = 4_000) String reason) {}
    record Tariff(@NotBlank @Size(max = 80) String title,
                  @NotNull @Positive BigDecimal amount, @Min(1) @Max(365) int durationDays) {}

    @GetMapping("/users")
    @Operation(summary = "Список пользователей и их полномочий",
            description = "Для следующей страницы передайте id последней записи в after.")
    List<Map<String,Object>> users(@AuthenticationPrincipal WebIdentity admin,
                                   @RequestParam(required = false) Long after,
                                   @RequestParam(defaultValue = "20") @Min(1) @Max(100) int limit) {
        return queries.users(admin.userId(), after, limit);
    }

    @PutMapping("/users/{id}/role")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Выдать или отозвать роль с записью в аудит")
    void role(@AuthenticationPrincipal WebIdentity admin, @PathVariable long id, @Valid @RequestBody RoleChange change) {
        if (change.grant()) administration.grantRole(admin.userId(), id, change.role(), change.reason());
        else administration.revokeRole(admin.userId(), id, change.role(), change.reason());
    }

    @PutMapping("/organizations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Обновить контакты хранителя по официальному источнику")
    void organization(@AuthenticationPrincipal WebIdentity admin, @PathVariable long id,
                      @Valid @RequestBody Organization organization) {
        administration.updateOrganization(admin.userId(), id, organization.phone(), organization.address(),
                organization.instructions(), organization.sourceUrl(), organization.verifiedOn());
    }

    @GetMapping("/tariffs")
    @Operation(summary = "Все тарифы, включая отключённые")
    List<Map<String,Object>> tariffs(@AuthenticationPrincipal WebIdentity admin) {
        return queries.allTariffs(admin.userId());
    }

    @PostMapping("/tariffs")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Создать тариф")
    ApiViews.Id tariff(@AuthenticationPrincipal WebIdentity admin, @Valid @RequestBody Tariff tariff) {
        return new ApiViews.Id(administration.tariff(admin.userId(), tariff.title(), tariff.amount(), tariff.durationDays()));
    }

    @PostMapping("/tariffs/{id}/retire")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Запретить новые заказы по тарифу")
    void retire(@AuthenticationPrincipal WebIdentity admin, @PathVariable long id) {
        administration.retireTariff(admin.userId(), id);
    }
}
