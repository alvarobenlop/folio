package es.folio.documents;

import es.folio.common.ApiException;
import es.folio.common.Page;
import es.folio.security.Can;
import jakarta.validation.Valid;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
class DocumentController {
    private final DocumentService service;

    record Flag(boolean value) {}
    record LinkRequest(Integer versionNo, boolean inline) {}

    @GetMapping("/documents")
    @Can("documents.read")
    Page<DocumentService.Row> list(@RequestParam(required = false) String q, @RequestParam(required = false) UUID clientId, @RequestParam(required = false) UUID caseId, @RequestParam(required = false) String category, @RequestParam(required = false) String visibility,
                                   @RequestParam(required = false) String status, @RequestParam(required = false) String tag, @RequestParam(required = false) String sort, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return service.list(q, clientId, caseId, category, visibility, status, tag, sort, page, size);
    }

    @GetMapping("/documents/{id}")
    @Can("documents.read")
    Map<String, Object> get(@PathVariable UUID id) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("document", service.head(id));
        m.put("versions", service.versions(id));
        m.put("allowedUserIds", service.allowed(id));
        return m;
    }

    @PostMapping(value = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Can("documents.write")
    Map<String, UUID> upload(@RequestPart("file") MultipartFile file, @RequestPart(value = "meta") @Valid DocumentService.Meta meta) throws IOException {
        return Map.of("id", service.upload(meta, file.getOriginalFilename(), file.getBytes(), "SUBIDA"));
    }

    @PostMapping(value = "/documents/{id}/versions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Can("documents.write")
    void version(@PathVariable UUID id, @RequestPart("file") MultipartFile file) throws IOException {
        service.addVersion(id, file.getOriginalFilename(), file.getBytes());
    }

    @PutMapping("/documents/{id}")
    @Can("documents.write")
    void update(@PathVariable UUID id, @Valid @RequestBody DocumentService.Meta meta) {
        service.update(id, meta);
    }

    @PostMapping("/documents/{id}/share")
    @Can("documents.share")
    void share(@PathVariable UUID id, @RequestBody Flag f) {
        service.share(id, f.value);
    }

    @PostMapping("/documents/{id}/archive")
    @Can("documents.write")
    void archive(@PathVariable UUID id, @RequestBody Flag f) {
        service.archive(id, f.value);
    }

    @DeleteMapping("/documents/{id}")
    @Can("documents.delete")
    void delete(@PathVariable UUID id) {
        service.delete(id);
    }

    @GetMapping("/documents/{id}/text")
    @Can("documents.read")
    List<DocumentService.PageText> text(@PathVariable UUID id) {
        return service.text(id);
    }

    @PostMapping("/documents/{id}/link")
    @Can("documents.read")
    Map<String, String> link(@PathVariable UUID id, @RequestBody LinkRequest r) {
        return Map.of("url", service.link(id, r.versionNo, r.inline));
    }

    @GetMapping("/files/{token}")
    ResponseEntity<byte[]> file(@PathVariable String token) {
        DocumentService.Content c;
        try {
            c = service.open(token);
        } catch (IllegalArgumentException e) {
            throw ApiException.notFound("Enlace");
        }
        // Solo se muestran en línea formatos que el navegador no ejecuta.
        boolean inline = c.inline() && (c.mime().equals(FileTypes.PDF) || c.mime().startsWith("image/") || c.mime().equals("text/plain"));
        MediaType type = c.mime().startsWith("text/") ? new MediaType(MediaType.parseMediaType(c.mime()), StandardCharsets.UTF_8) : MediaType.parseMediaType(c.mime());
        byte[] data = c.mime().startsWith("text/") ? FileTypes.decode(c.data()).getBytes(StandardCharsets.UTF_8) : c.data();
        return ResponseEntity.ok().contentType(type).cacheControl(CacheControl.noStore().cachePrivate())
                .header("Content-Disposition", (inline ? ContentDisposition.inline() : ContentDisposition.attachment()).filename(c.fileName(), StandardCharsets.UTF_8).build().toString()).body(data);
    }
}
