package ru.itmo.is.poteryashki.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.itmo.is.poteryashki.service.AdministrationService;
import ru.itmo.is.poteryashki.service.CourseQueries;
import ru.itmo.is.poteryashki.web.WebIdentity;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/complaints")
@RequiredArgsConstructor
@Tag(name = "UC-04 · Споры")
@SecurityRequirement(name = ApiConfiguration.BEARER)
class DisputeApi {
    private final AdministrationService administration;
    private final CourseQueries queries;

    record Complaint(@Positive Long listingId, @Positive Long reportedUserId, @NotBlank @Size(max = 4_000) String reason) {}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Подать жалобу на объявление или пользователя",
            description = "Укажите ровно одну цель жалобы.")
    ApiViews.Id complain(@AuthenticationPrincipal WebIdentity actor, @Valid @RequestBody Complaint request) {
        return new ApiViews.Id(administration.complain(actor.userId(), request.listingId(), request.reportedUserId(), request.reason()));
    }

    @GetMapping
    @Operation(summary = "Мои жалобы и решения по ним")
    List<Map<String,Object>> own(@AuthenticationPrincipal WebIdentity actor) {
        return queries.ownComplaints(actor.userId());
    }
}
