package es.folio.comms;

import es.folio.ai.DraftService;
import es.folio.common.ApiException;
import es.folio.common.Page;
import es.folio.security.Can;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
class CommsController {
    private final CommsService comms;
    private final DraftService drafts;

    record Body(@NotBlank(message = "Escriba el mensaje") @Size(max = 20_000) String body) {}
    record Flag(boolean value) {}
    record Suggest(@NotBlank(message = "Indique qué quiere comunicar") @Size(max = 4000) String instructions) {}

    @GetMapping("/threads")
    @Can("communications.use")
    Page<CommsService.Row> list(@RequestParam(required = false) String q, @RequestParam(required = false) String channel, @RequestParam(required = false) String status, @RequestParam(required = false) UUID clientId, @RequestParam(required = false) UUID caseId,
                                @RequestParam(required = false) Boolean awaiting, @RequestParam(required = false) Boolean drafts, @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
                                @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "30") int size) {
        return comms.list(q, channel, status, clientId, caseId, awaiting, drafts, from, to, page, size);
    }

    @GetMapping("/threads/{id}")
    @Can("communications.use")
    Map<String, Object> get(@PathVariable UUID id) {
        return Map.of("thread", comms.thread(id), "messages", comms.messages(id));
    }

    @PostMapping("/threads")
    @Can("communications.use")
    Map<String, UUID> create(@Valid @RequestBody CommsService.ThreadInput in) {
        return Map.of("id", comms.create(in));
    }

    @PostMapping("/threads/{id}/messages")
    @Can("communications.use")
    Map<String, UUID> add(@PathVariable UUID id, @Valid @RequestBody CommsService.MessageInput in) {
        return Map.of("id", comms.add(id, in, false));
    }

    @PostMapping("/threads/{id}/received")
    @Can("communications.use")
    Map<String, UUID> received(@PathVariable UUID id, @Valid @RequestBody Body b) {
        return Map.of("id", comms.received(id, b.body));
    }

    /** Texto propuesto a partir de la plantilla y, si hay un modelo configurado, redactado por él. Queda como borrador. */
    @PostMapping("/threads/{id}/suggest")
    @Can("ai.use")
    Map<String, UUID> suggest(@PathVariable UUID id, @Valid @RequestBody Suggest s) {
        CommsService.Row t = comms.thread(id);
        if (t.caseId() == null) throw ApiException.invalid("La conversación debe estar ligada a un expediente para preparar un texto");
        DraftService.Row d = drafts.create(new DraftService.Input(t.caseId(), "COMUNICACION", s.instructions));
        boolean ai = !"LOCAL".equals(d.provider());
        UUID m = comms.add(id, new CommsService.MessageInput(d.content(), false, null), ai);
        drafts.discard(d.id());
        return Map.of("id", m);
    }

    @PostMapping("/threads/{id}/close")
    @Can("communications.use")
    void close(@PathVariable UUID id, @RequestBody Flag f) {
        comms.close(id, f.value);
    }

    @PutMapping("/messages/{id}")
    @Can("communications.use")
    void edit(@PathVariable UUID id, @Valid @RequestBody Body b) {
        comms.edit(id, b.body);
    }

    @PostMapping("/messages/{id}/send")
    @Can("communications.use")
    CommsService.Message send(@PathVariable UUID id) {
        return comms.send(id);
    }

    @DeleteMapping("/messages/{id}")
    @Can("communications.use")
    void discard(@PathVariable UUID id) {
        comms.discard(id);
    }
}
