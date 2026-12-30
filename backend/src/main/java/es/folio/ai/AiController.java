package es.folio.ai;

import es.folio.audit.Audit;
import es.folio.common.ApiException;
import es.folio.common.Crypto;
import es.folio.common.Db;
import es.folio.common.Page;
import es.folio.documents.Exporter;
import es.folio.security.Access;
import es.folio.security.Auth;
import es.folio.security.Can;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
class AiController {
    private final AiService ai;
    private final DraftService drafts;
    private final Retriever retriever;
    private final ToolRegistry tools;
    private final Anonymizer anonymizer;
    private final Access access;
    private final Audit audit;
    private final Crypto crypto;
    private final Db db;

    record Ask(UUID conversationId, UUID caseId, @NotBlank(message = "Escriba su consulta") @Size(max = 6000, message = "Máximo 6000 caracteres") String message) {}
    record Config(@NotBlank @Pattern(regexp = "LOCAL|ANTHROPIC|OPENAI", message = "Proveedor no válido") String provider, boolean anonymize) {}
    record TextIn(UUID caseId, @NotBlank(message = "Escriba el texto") @Size(max = 200_000) String text) {}
    record ToolPermission(@NotNull UUID roleId, @NotBlank String tool, boolean allowed) {}
    record Conversation(UUID id, UUID caseId, String caseReference, String title, Instant createdAt) {}
    record Message(UUID id, String role, String content, JsonNode sources, JsonNode tools, Instant createdAt) {}
    record Request(UUID id, String userName, String origin, String provider, String model, String action, String tool, String caseReference, String status, boolean anonymized, int replacedItems, Integer inputTokens, Integer outputTokens, Integer durationMs, String confirmation, String error, Instant createdAt) {}
    record Mapping(String token, String kind, String valueEnc) {}

    @GetMapping("/status")
    @Can("ai.use")
    Map<String, Object> status() {
        return ai.status();
    }

    @PutMapping("/config")
    @Can("settings.manage")
    void configure(@Valid @RequestBody Config c) {
        ai.configure(c.provider, c.anonymize);
    }

    // ---------- Conversaciones ----------
    @PostMapping("/ask")
    @Can("ai.use")
    AiService.Answer ask(@Valid @RequestBody Ask a) {
        return ai.ask(a.conversationId, a.caseId, a.message.trim());
    }

    @GetMapping("/conversations")
    @Can("ai.use")
    List<Conversation> conversations(@RequestParam(required = false) UUID caseId) {
        return db.list(Conversation.class, "select c.id, c.case_id, (select reference from cases where id = c.case_id) case_reference, c.title, c.created_at from ai_conversations c where c.user_id = :me and (:k::uuid is null or c.case_id = :k) order by c.created_at desc limit 50", "me", Access.me(), "k", caseId);
    }

    private UUID own(UUID id) {
        return db.one(UUID.class, "select id from ai_conversations where id = :id and user_id = :me", "id", id, "me", Access.me()).orElseThrow(() -> ApiException.notFound("Conversación"));
    }

    @GetMapping("/conversations/{id}")
    @Can("ai.use")
    List<Message> conversation(@PathVariable UUID id) {
        return db.list(Message.class, "select id, role, content, sources, tools, created_at from ai_messages where conversation_id = :c order by created_at", "c", own(id));
    }

    @DeleteMapping("/conversations/{id}")
    @Can("ai.use")
    void forget(@PathVariable UUID id) {
        db.run("delete from ai_conversations where id = :id", "id", own(id));
    }

    // ---------- Propuestas ----------
    @GetMapping("/actions")
    @Can("ai.use")
    List<AiService.Action> actions(@RequestParam(defaultValue = "true") boolean pending) {
        return ai.actions(pending);
    }

    @PostMapping("/actions/{id}/confirm")
    @Can("ai.use")
    AiService.Action confirm(@PathVariable UUID id) {
        return ai.confirm(id);
    }

    @PostMapping("/actions/{id}/reject")
    @Can("ai.use")
    AiService.Action reject(@PathVariable UUID id) {
        return ai.reject(id);
    }

    // ---------- Documentos y expedientes ----------
    @GetMapping("/search")
    @Can("ai.use")
    List<Retriever.Passage> search(@RequestParam String q, @RequestParam(required = false) UUID caseId, @RequestParam(required = false) UUID documentId) {
        return retriever.search(q, caseId, documentId, 10);
    }

    @PostMapping("/documents/{id}/analysis")
    @Can("ai.use")
    Map<String, Object> analyze(@PathVariable UUID id) {
        return ai.analyze(id);
    }

    @PostMapping("/cases/{id}/summary")
    @Can("ai.use")
    Map<String, Object> summary(@PathVariable UUID id) {
        return ai.summary(id);
    }

    // ---------- Borradores ----------
    @GetMapping("/drafts")
    @Can("ai.use")
    List<DraftService.Row> drafts(@RequestParam(required = false) UUID caseId) {
        return drafts.list(caseId);
    }

    @PostMapping("/drafts")
    @Can("ai.use")
    DraftService.Row draft(@Valid @RequestBody DraftService.Input in) {
        return drafts.create(in);
    }

    @GetMapping("/drafts/{id}")
    @Can("ai.use")
    DraftService.Row draft(@PathVariable UUID id) {
        return drafts.get(id);
    }

    @PutMapping("/drafts/{id}")
    @Can("ai.use")
    DraftService.Row edit(@PathVariable UUID id, @Valid @RequestBody DraftService.Edit e) {
        return drafts.edit(id, e);
    }

    @PostMapping("/drafts/{id}/approve")
    @Can("documents.write")
    DraftService.Row approve(@PathVariable UUID id) {
        return drafts.approve(id);
    }

    @PostMapping("/drafts/{id}/discard")
    @Can("ai.use")
    DraftService.Row discard(@PathVariable UUID id) {
        return drafts.discard(id);
    }

    @GetMapping("/drafts/{id}/export")
    @Can("ai.use")
    ResponseEntity<byte[]> export(@PathVariable UUID id, @RequestParam(defaultValue = "pdf") String format) {
        DraftService.Row d = drafts.get(id);
        return Exporter.response(drafts.doc(d), format, d.title());
    }

    // ---------- Seudonimización ----------
    @PostMapping("/anonymize")
    @Can("ai.use")
    Map<String, Object> anonymize(@Valid @RequestBody TextIn in) {
        if (in.caseId != null) access.requireCaseContent(in.caseId);
        Anonymizer.Session s = anonymizer.open(in.caseId);
        return Map.of("text", s.hide(in.text), "replaced", s.replaced());
    }

    /** Volver a identificar es una operación sensible: exige acceso al expediente y queda en auditoría. */
    @PostMapping("/reidentify")
    @Can("ai.use")
    @Transactional
    Map<String, Object> reidentify(@Valid @RequestBody TextIn in) {
        if (in.caseId == null) throw ApiException.field("caseId", "Elija el expediente");
        access.requireCaseContent(in.caseId);
        audit.log("REIDENTIFICAR", "EXPEDIENTE", in.caseId, "Recuperación de datos identificativos en un texto seudonimizado");
        return Map.of("text", anonymizer.open(in.caseId).reveal(in.text));
    }

    @GetMapping("/cases/{id}/mappings")
    @Can("audit.read")
    @Transactional
    List<Map<String, Object>> mappings(@PathVariable UUID id) {
        access.requireCaseContent(id);
        audit.log("REIDENTIFICAR", "EXPEDIENTE", id, "Consulta de la correspondencia de seudónimos");
        return db.list(Mapping.class, "select token, kind, value_enc from anonymization_mappings where case_id = :c order by created_at", "c", id).stream().map(m -> Map.<String, Object>of("token", m.token, "kind", m.kind, "value", crypto.decryptText(m.valueEnc))).toList();
    }

    // ---------- Registro y permisos de herramientas ----------
    @GetMapping("/requests")
    @Can("ai.use")
    Page<Request> requests(@RequestParam(required = false) String origin, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return db.query("r.id, u.full_name user_name, r.origin, r.provider, r.model, r.action, r.tool, k.reference case_reference, r.status, r.anonymized, r.replaced_items, r.input_tokens, r.output_tokens, r.duration_ms, r.confirmation, r.error, r.created_at", "ai_requests r left join users u on u.id = r.user_id left join cases k on k.id = r.case_id")
                .eq("r.origin = :origin", "origin", origin).when(!Auth.can("audit.read"), "r.user_id = :me", "me", Access.me()).order(null, Map.of(), "r.created_at desc").page(Request.class, page, size);
    }

    @GetMapping("/tools")
    @Can("ai.use")
    Map<String, Object> tools() {
        List<String> mine = tools.allowed(true).stream().map(ToolRegistry.Tool::name).toList();
        return Map.of("tools", tools.all().stream().map(t -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", t.name());
            m.put("title", t.title());
            m.put("description", t.description());
            m.put("permission", t.permission());
            m.put("write", t.write());
            m.put("allowed", mine.contains(t.name()));
            return m;
        }).toList(), "restricted", ToolRegistry.RESTRICTED);
    }

    @GetMapping("/tool-permissions")
    @Can("users.manage")
    List<Map<String, Object>> denied() {
        return db.maps("select role_id, tool, allowed from ai_tool_permissions where not allowed");
    }

    @PutMapping("/tool-permissions")
    @Can("users.manage")
    @Transactional
    void permission(@Valid @RequestBody ToolPermission p) {
        if (tools.all().stream().noneMatch(t -> t.name().equals(p.tool))) throw ApiException.notFound("Herramienta");
        String role = db.one(String.class, "select name from roles where id = :r", "r", p.roleId).orElseThrow(() -> ApiException.notFound("Rol"));
        db.run("insert into ai_tool_permissions (role_id, tool, allowed) values (:r, :t, :a) on conflict (role_id, tool) do update set allowed = excluded.allowed", "r", p.roleId, "t", p.tool, "a", p.allowed);
        audit.log("PERMISOS", "HERRAMIENTA_IA", null, (p.allowed ? "Permitida" : "Retirada") + " la herramienta " + p.tool + " al rol " + role);
    }
}
