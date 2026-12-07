package ru.itmo.is.poteryashki.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.itmo.is.poteryashki.service.CourseQueries;
import ru.itmo.is.poteryashki.web.PrivateFiles;
import ru.itmo.is.poteryashki.web.WebIdentity;

import java.io.IOException;

@RestController
@RequestMapping("/api/v1/files")
@RequiredArgsConstructor
@SecurityRequirement(name = ApiConfiguration.BEARER)
class FilesApi {
    private final CourseQueries queries;
    private final PrivateFiles files;

    @GetMapping(value = "/photos/{id}", produces = {"image/jpeg", "image/png", "image/webp"})
    @Tag(name = "UC-02 · Объявления")
    @Operation(summary = "Скачать фотографию доступного объявления")
    ResponseEntity<byte[]> photo(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id) throws IOException {
        var photo = queries.photo(actor.userId(), id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(photo.get("media_type").toString()))
                .body(files.read(photo.get("object_key").toString()));
    }

    @GetMapping(value = "/permissions/{id}/evidence", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @Tag(name = "UC-05 · Аукционы")
    @Operation(summary = "Скачать документ по своей заявке или для модерации")
    ResponseEntity<byte[]> evidence(@AuthenticationPrincipal WebIdentity actor, @PathVariable long id) throws IOException {
        var permission = queries.evidence(actor.userId(), id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"evidence\"")
                .body(files.read(permission.get("evidence_object_key").toString()));
    }
}
