package es.folio;

import static org.assertj.core.api.Assertions.assertThat;

import es.folio.automation.Reminders;
import java.awt.Color;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class DocumentsAndAgendaIT extends IntegrationTest {
    static final String[] SENTENCIA = {"JUZGADO DE PRIMERA INSTANCIA N.º 12 DE MADRID", "NIG: 28079 00 2 2026 0012345", "Procedimiento ordinario n.º 345/2026", "SENTENCIA n.º 88/2026", "En Madrid, a 14 de septiembre de 2026.",
        "Demandante: Lucía Ferrer Olmo", "Demandada: Construcciones Alborada S.L.", "FALLO: se condena a la demandada a pagar 12.450,30 euros.", "Contra esta resolución cabe recurso de apelación en el plazo de veinte días."};

    @Autowired private Reminders reminders;

    @Test
    void subidaTextoBusquedaVersionesYDescargaFirmada() throws Exception {
        Actor a = actor(newOrg(), "ADMIN");
        UUID k = newCase(a, newClient(a, "Lucía", "Ferrer Olmo"), "Reclamación");
        UUID d = newDocument(a, k, "Sentencia", "SENTENCIA", SENTENCIA);
        assertThat(textStatus(a, d)).isEqualTo("COMPLETADO");
        Res found = get(a, "/api/documents?q=apelacion").expect(200);
        assertThat(found.json().path("total").asInt()).isEqualTo(1);
        assertThat(found.json().path("items").get(0).path("snippet").asString()).contains("«apelación»");
        upload(a, "/api/documents/" + d + "/versions", "file", "corregida.pdf", pdf("Texto corregido con aclaración"), null).expect(200);
        assertThat(textStatus(a, d)).isEqualTo("COMPLETADO");
        assertThat(get(a, "/api/documents/" + d + "/text").json().get(0).path("text").asString()).contains("aclaración");
        Res link = post(a, "/api/documents/" + d + "/link", obj("versionNo", 1, "inline", true)).expect(200);
        Res file = get(a, link.str("url")).expect(200);
        assertThat(file.raw().getContentAsByteArray()).startsWith("%PDF".getBytes());
        assertThat(file.raw().getHeader("Content-Disposition")).startsWith("inline");
        Actor other = actor(a.org(), "ADMIN");
        get(other, link.str("url")).expect(404);
        get(a, link.str("url") + "0").expect(404);
        // En disco solo hay contenido cifrado.
        String key = tenants.inOrg(a.org(), a.id(), () -> db.one(String.class, "select storage_key from document_versions where document_id = :d and version_no = 1", "d", d).orElseThrow());
        assertThat(new String(java.nio.file.Files.readAllBytes(java.nio.file.Path.of("target/test-files", key)), StandardCharsets.ISO_8859_1)).doesNotContain("%PDF");
    }

    @Test
    void rechazaArchivosDisfrazadosYVirusDePrueba() {
        Actor a = actor(newOrg(), "ADMIN");
        var meta = obj("name", "x", "category", "OTRO");
        upload(a, "/api/documents", "file", "contrato.pdf", "MZ esto no es un PDF".getBytes(), meta).expect(422);
        upload(a, "/api/documents", "file", "programa.exe", new byte[] {'M', 'Z', 0, 1}, meta).expect(422);
        upload(a, "/api/documents", "file", "pagina.html", "<script>alert(1)</script>".getBytes(), meta).expect(422);
        String eicar = "X5O!P%@AP[4\\PZX54(P^)7CC)7}$" + "EICAR-STANDARD-ANTIVIRUS-TEST-FILE!$H+H*";
        upload(a, "/api/documents", "file", "nota.txt", eicar.getBytes(), meta).expect(422);
        assertThat(get(a, "/api/documents").json().path("total").asInt()).isZero();
    }

    @Test
    void reconoceElTextoDeUnaImagenEscaneada() throws Exception {
        Actor a = actor(newOrg(), "ADMIN");
        BufferedImage img = new BufferedImage(1400, 420, BufferedImage.TYPE_INT_RGB);
        var g = img.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING, java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 1400, 420);
        g.setColor(Color.BLACK);
        g.setFont(new Font(Font.SERIF, Font.PLAIN, 44));
        g.drawString("Contrato de arrendamiento de vivienda", 80, 130);
        g.drawString("La renta mensual será de 950 euros.", 80, 220);
        g.dispose();
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(img, "png", png);
        UUID d = upload(a, "/api/documents", "file", "escaneo.png", png.toByteArray(), obj("name", "Escaneo", "category", "CONTRATO")).expect(200).id();
        assertThat(textStatus(a, d)).isEqualTo("COMPLETADO");
        Res r = get(a, "/api/documents/" + d);
        assertThat(r.json().path("versions").get(0).path("textMethod").asString()).isEqualTo("OCR");
        assertThat(get(a, "/api/documents/" + d + "/text").json().get(0).path("text").asString()).contains("arrendamiento").contains("950");
    }

    @Test
    void documentoRestringidoYCategoriasPorRol() {
        UUID org = newOrg();
        Actor admin = actor(org, "ADMIN");
        Actor lawyer = actor(org, "ABOGADO");
        Actor office = actor(org, "ADMINISTRACION");
        UUID client = newClient(admin, "Raúl", "Peña Gil");
        UUID k = post(admin, "/api/cases", obj("title", "Despido", "clientId", client, "areaId", area(admin), "responsibleId", lawyer.id())).expect(200).id();
        UUID judgment = newDocument(admin, k, "Sentencia", "SENTENCIA", "Texto reservado");
        UUID invoice = newDocument(admin, k, "Minuta", "FACTURA", "Honorarios");
        get(lawyer, "/api/documents/" + judgment).expect(200);
        get(office, "/api/documents/" + judgment).expect(404);
        get(office, "/api/documents/" + invoice).expect(200);
        put(admin, "/api/documents/" + judgment, obj("name", "Sentencia", "category", "SENTENCIA", "caseId", k, "visibility", "RESTRINGIDO", "allowedUserIds", List.of())).expect(200);
        get(lawyer, "/api/documents/" + judgment).expect(404);
        assertThat(get(lawyer, "/api/documents?q=reservado").json().path("total").asInt()).isZero();
        put(admin, "/api/documents/" + judgment, obj("name", "Sentencia", "category", "SENTENCIA", "caseId", k, "visibility", "RESTRINGIDO", "allowedUserIds", List.of(lawyer.id()))).expect(200);
        get(lawyer, "/api/documents/" + judgment).expect(200);
    }

    @Test
    void importacionDeNotificacionConConfirmacionHumana() throws Exception {
        Actor a = actor(newOrg(), "ADMIN");
        UUID k = post(a, "/api/cases", obj("title", "Ordinario", "clientId", newClient(a, "Lucía", "Ferrer Olmo"), "areaId", area(a), "responsibleId", a.id(), "nig", "2807900220260012345")).expect(200).id();
        ByteArrayOutputStream zip = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(zip)) {
            z.putNextEntry(new ZipEntry("../../sentencia.pdf"));
            z.write(pdf(SENTENCIA));
            z.putNextEntry(new ZipEntry("leeme.txt"));
            z.write("no se importa".getBytes(StandardCharsets.UTF_8));
        }
        Res r = upload(a, "/api/notices/import?receivedOn=2026-09-15", "files", "lexnet.zip", zip.toByteArray(), null).expect(200);
        assertThat(r.json().path("ids").size()).isEqualTo(1);
        String id = r.json().path("ids").get(0).asString();
        Res n = get(a, "/api/notices/" + id).expect(200);
        assertThat(n.str("documentName")).isEqualTo("sentencia.pdf");
        assertThat(n.str("suggestedCaseId")).isEqualTo(k.toString());
        assertThat(n.json().path("extraction").path("documentType").asString()).isEqualTo("SENTENCIA");
        assertThat(n.json().path("extraction").path("deadlines").get(0).path("quantity").asInt()).isEqualTo(20);
        assertThat(get(a, "/api/deadlines").json().path("total").asInt()).as("nada se crea sin confirmar").isZero();
        String rule = rule(a, "LEC_APELACION");
        var confirm = obj("caseId", k, "receivedOn", "2026-09-15", "documentName", "Sentencia 88/2026", "activity", obj("create", true, "title", "Sentencia notificada"),
                "deadlines", List.of(obj("caseId", k, "title", "Apelación", "calculation", obj("ruleId", rule, "notifiedOn", "2026-09-15", "mode", "DIRECTA"))), "tasks", List.of(obj("title", "Informar al cliente")));
        Res done = post(a, "/api/notices/" + id + "/confirm", confirm).expect(200);
        post(a, "/api/notices/" + id + "/confirm", confirm).expect(409);
        Res d = get(a, "/api/deadlines/" + done.json().path("deadlineIds").get(0).asString()).expect(200);
        assertThat(d.str("status")).isEqualTo("PROPUESTO");
        assertThat(d.str("dueOn")).isEqualTo("2026-10-14");
        assertThat(d.json().path("calculation").path("result").path("steps").size()).isGreaterThan(1);
        assertThat(get(a, "/api/cases/" + k + "/activities").json().toString()).contains("Sentencia notificada");
    }

    private String rule(Actor a, String code) {
        for (var r : get(a, "/api/deadline-rules").expect(200).json()) if (r.path("code").asString().equals(code)) return r.path("id").asString();
        throw new AssertionError("Regla no encontrada: " + get(a, "/api/deadline-rules").json().findValuesAsString("code"));
    }

    @Test
    void cicloDeVidaDelPlazo() {
        UUID org = newOrg();
        Actor a = actor(org, "ADMIN");
        UUID k = newCase(a, newClient(a, "Nora", "Vela Sanz"), "Monitorio");
        UUID d = post(a, "/api/deadlines", obj("caseId", k, "title", "Oposición", "calculation", obj("ruleId", rule(a, "LEC_APELACION"), "notifiedOn", "2026-09-15"))).expect(200).id();
        post(a, "/api/deadlines/" + d + "/complete", null).expect(409);
        post(a, "/api/deadlines/" + d + "/confirm", null).expect(200);
        delete(a, "/api/deadlines/" + d).expect(409);
        // Cambiar el vencimiento obliga a confirmar otra vez y deja rastro del cambio manual.
        put(a, "/api/deadlines/" + d, obj("caseId", k, "title", "Oposición", "dueOn", "2026-10-13", "calculation", obj("ruleId", rule(a, "LEC_APELACION"), "notifiedOn", "2026-09-15"))).expect(200);
        Res r = get(a, "/api/deadlines/" + d);
        assertThat(r.str("status")).isEqualTo("PROPUESTO");
        assertThat(r.json().path("calculation").path("manualDueOn").asString()).isEqualTo("2026-10-13");
        post(a, "/api/deadlines/" + d + "/confirm", null).expect(200);
        post(a, "/api/deadlines/" + d + "/complete", null).expect(200);
        assertThat(get(a, "/api/deadlines/" + d).str("status")).isEqualTo("CUMPLIDO");
    }

    @Test
    void avisosSinDuplicadosYAutomatizacionesUnaVez() {
        UUID org = newOrg();
        Actor a = actor(org, "ADMIN");
        UUID k = newCase(a, newClient(a, "Olga", "Rey Cano"), "Divorcio");
        // Las reglas iniciales crean las tareas de apertura.
        await(() -> get(a, "/api/tasks?caseId=" + k).json().path("total").asInt() == 2);
        post(a, "/api/deadlines", obj("caseId", k, "title", "Contestación", "dueOn", LocalDate.now().plusDays(1).toString())).expect(200);
        reminders.run(LocalDate.now());
        reminders.run(LocalDate.now());
        await(() -> get(a, "/api/notifications").json().path("items").toString().contains("Plazo próximo"));
        long n = get(a, "/api/notifications").json().path("items").findValuesAsString("type").stream().filter("PLAZO"::equals).count();
        assertThat(n).isEqualTo(1);
        assertThat(get(a, "/api/automations/executions").json().findValuesAsString("status")).doesNotContain("ERROR", "EN_CURSO");
    }

    @Test
    void tareasCitasYAgenda() {
        UUID org = newOrg();
        Actor a = actor(org, "ADMIN");
        Actor junior = actor(org, "COLABORADOR");
        UUID t = post(a, "/api/tasks", obj("title", "Preparar vista", "assigneeId", junior.id(), "priority", "ALTA", "dueOn", LocalDate.now().toString())).expect(200).id();
        assertThat(get(junior, "/api/notifications").json().path("unread").asInt()).isEqualTo(1);
        post(junior, "/api/tasks/" + t + "/comments", obj("body", "Empiezo hoy")).expect(200);
        post(junior, "/api/tasks/" + t + "/status", obj("status", "COMPLETADA")).expect(200);
        Res d = get(a, "/api/tasks/" + t).expect(200);
        assertThat(d.json().path("task").path("completedAt").isNull()).isFalse();
        assertThat(d.json().path("history").size()).isEqualTo(2);
        UUID own = post(a, "/api/tasks", obj("title", "Asunto reservado de dirección")).expect(200).id();
        get(junior, "/api/tasks/" + own).expect(404);
        post(a, "/api/appointments", obj("title", "Reunión inicial", "type", "REUNION", "startsAt", LocalDate.now() + "T10:00:00Z")).expect(200);
        Res agenda = get(a, "/api/agenda?from=" + LocalDate.now() + "&to=" + LocalDate.now().plusDays(1)).expect(200);
        assertThat(agenda.json().findValuesAsString("kind")).contains("CITA");
        assertThat(get(a, "/api/agenda.ics?from=" + LocalDate.now() + "&to=" + LocalDate.now().plusDays(1)).expect(200).raw().getContentAsByteArray()).startsWith("BEGIN:VCALENDAR".getBytes());
    }
}
