package es.folio;

import static org.assertj.core.api.Assertions.assertThat;

import es.folio.automation.Reminders;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class BillingIT extends IntegrationTest {
    @Autowired private Reminders reminders;

    record Setup(Actor a, UUID client, UUID caseId) {}

    Setup setup() {
        Actor a = actor(newOrg(), "ADMIN");
        tenants.runInOrg(a.org(), a.id(), () -> db.run("update organizations set tax_id = 'B12345674', address = 'Calle Mayor 1', iban = 'ES9121000418450200051332' where id = :o", "o", a.org()));
        UUID c = post(a, "/api/clients", obj("kind", "PERSONA_JURIDICA", "legalName", "Talleres Norte S.L.", "taxId", "B87654323", "address", "Avenida del Puerto 3", "city", "Valencia", "email", "talleres@cliente.example")).expect(200).id();
        return new Setup(a, c, newCase(a, c, "Reclamación a proveedor"));
    }

    static Map<String, Object> line(String kind, String desc, Object q, Object price, Object vat) {
        return obj("kind", kind, "description", desc, "quantity", q, "unitPrice", price, "vatRate", vat);
    }

    static BigDecimal money(Res r, String object, String field) {
        return r.json().path(object).path(field).decimalValue().setScale(2);
    }

    UUID invoice(Setup s, Object price) {
        return post(s.a, "/api/invoices", obj("clientId", s.client, "caseId", s.caseId, "irpfRate", 15, "lines", List.of(line("HONORARIOS", "Asistencia letrada", 1, price, 21)))).expect(200).id();
    }

    /** El acceso reserva a la persona y anota en el despacho; la emisión reserva el despacho y anota a la persona. Con bloqueos completos se esperaban la una a la otra. */
    @Test
    void entrarMientrasSeEmitenFacturasNoSeBloquea() throws Exception {
        Setup s = setup();
        List<UUID> drafts = java.util.stream.IntStream.range(0, 40).mapToObj(i -> invoice(s, 100 + i)).toList();
        limiter.reset();
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var logins = pool.submit(() -> {
                List<String> l = new java.util.ArrayList<>();
                for (int i = 0; i < 40; i++) { limiter.reset(); l.add(login(s.a.email(), PASSWORD)); }
                return l;
            });
            for (UUID id : drafts) post(s.a, "/api/invoices/" + id + "/issue", null).expect(200);
            assertThat(logins.get()).doesNotContainNull();
        }
    }

    @Test
    void presupuestoAceptadoGeneraHojaDeEncargoYFactura() {
        Setup s = setup();
        UUID b = post(s.a, "/api/budgets", obj("clientId", s.client, "caseId", s.caseId, "title", "Fase declarativa", "irpfRate", 15, "paymentTerms", "50 % al inicio", "conditions", "Primera instancia", "lines", List.of(line("HONORARIOS", "Demanda", 1, 1500, 21), line("SUPLIDO", "Tasa", 1, 300, 21)))).expect(200).id();
        Res r = get(s.a, "/api/budgets/" + b).expect(200);
        assertThat(money(r, "budget", "total")).isEqualByComparingTo("1890.00"); // 1500 + 315 - 225 + 300
        post(s.a, "/api/budgets/" + b + "/decision", obj("accept", true, "by", "Cliente")).expect(409);
        post(s.a, "/api/budgets/" + b + "/send", null).expect(200);
        put(s.a, "/api/budgets/" + b, obj("clientId", s.client, "title", "x", "lines", List.of(line("HONORARIOS", "Demanda", 1, 1, 21)))).expect(409);
        post(s.a, "/api/budgets/" + b + "/decision", obj("accept", true, "by", "Cliente")).expect(200);
        await(() -> get(s.a, "/api/letters").json().size() == 1);
        Res l = get(s.a, "/api/letters");
        assertThat(l.json().get(0).path("body").asString()).contains("Talleres Norte S.L.", "Demanda: 1.500,00 €", "50 % al inicio").doesNotContain("{{");
        UUID i = post(s.a, "/api/budgets/" + b + "/invoice", null).expect(200).id();
        post(s.a, "/api/budgets/" + b + "/invoice", null).expect(409);
        assertThat(money(get(s.a, "/api/invoices/" + i), "invoice", "total")).isEqualByComparingTo("1890.00");
        for (String f : List.of("pdf", "docx")) assertThat(get(s.a, "/api/budgets/" + b + "/export?format=" + f).expect(200).raw().getContentAsByteArray().length).isGreaterThan(2000);
        assertThat(get(s.a, "/api/letters/" + l.json().get(0).path("id").asString() + "/export?format=docx").expect(200).raw().getContentAsByteArray()).startsWith("PK".getBytes());
    }

    @Test
    void emisionInalterableCadenaYRectificativa() throws Exception {
        Setup s = setup();
        UUID i = invoice(s, 1000);
        Res n = post(s.a, "/api/invoices/" + i + "/issue", obj()).expect(200);
        assertThat(n.str("number")).isEqualTo("A" + LocalDate.now().getYear() + "/0001");
        post(s.a, "/api/invoices/" + i + "/issue", obj()).expect(409);
        put(s.a, "/api/invoices/" + i, obj("clientId", s.client, "lines", List.of(line("HONORARIOS", "x", 1, 1, 21)))).expect(409);
        delete(s.a, "/api/invoices/" + i).expect(409);
        // Tampoco se puede alterar directamente en la base de datos.
        assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> tenants.runInOrg(s.a.org(), s.a.id(), () -> db.run("update invoices set total = 1 where id = :i", "i", i)))).isNotNull();
        assertThat(org.assertj.core.api.Assertions.catchThrowable(() -> tenants.runInOrg(s.a.org(), s.a.id(), () -> db.run("delete from invoice_records")))).isNotNull();
        UUID r = post(s.a, "/api/invoices/" + i + "/rectify", obj("reason", "Importe pactado distinto")).expect(200).id();
        assertThat(money(get(s.a, "/api/invoices/" + r), "invoice", "total")).isEqualByComparingTo("-1060.00");
        assertThat(get(s.a, "/api/invoices/" + i).json().path("invoice").path("status").asString()).isEqualTo("RECTIFICADA");
        post(s.a, "/api/invoices/" + i + "/rectify", obj("reason", "otra vez")).expect(409);
        List<UUID> more = java.util.stream.IntStream.range(0, 10).mapToObj(x -> invoice(s, 100 + x)).toList();
        try (var pool = Executors.newFixedThreadPool(6)) {
            for (var f : pool.invokeAll(more.stream().<Callable<Res>>map(x -> () -> post(s.a, "/api/invoices/" + x + "/issue", obj()).expect(200)).toList())) f.get();
        }
        Res chain = get(s.a, "/api/invoices/chain").expect(200);
        assertThat(chain.json().path("ok").asBoolean()).isTrue();
        assertThat(chain.json().path("records").asInt()).isEqualTo(12);
        List<Integer> numbers = tenants.inOrg(s.a.org(), s.a.id(), () -> db.list(Integer.class, "select number from invoices where series = 'A' order by number"));
        assertThat(numbers).containsExactlyElementsOf(java.util.stream.IntStream.rangeClosed(1, 11).boxed().toList());
        byte[] pdf = get(s.a, "/api/invoices/" + i + "/export").expect(200).raw().getContentAsByteArray();
        try (var d = org.apache.pdfbox.Loader.loadPDF(pdf)) {
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(d)).contains("Factura A" + LocalDate.now().getYear() + "/0001", "1.060,00 €", "Talleres Norte S.L.");
        }
    }

    @Test
    void cobrosParcialesIdempotentesYSinExceso() throws Exception {
        Setup s = setup();
        UUID i = invoice(s, 1000);
        var pay = obj("amount", 500, "method", "TRANSFERENCIA", "idempotencyKey", "cobro-1");
        post(s.a, "/api/invoices/" + i + "/payments", pay).expect(409);
        post(s.a, "/api/invoices/" + i + "/issue", obj()).expect(200);
        try (var pool = Executors.newFixedThreadPool(4)) {
            for (var f : pool.invokeAll(java.util.Collections.<Callable<Res>>nCopies(4, () -> post(s.a, "/api/invoices/" + i + "/payments", pay)))) f.get().expect(200);
        }
        assertThat(money(get(s.a, "/api/invoices/" + i), "invoice", "paidAmount")).isEqualByComparingTo("500.00");
        post(s.a, "/api/invoices/" + i + "/payments", obj("amount", 600, "method", "TARJETA", "idempotencyKey", "cobro-2")).expect(422);
        post(s.a, "/api/invoices/" + i + "/payments", obj("amount", 560, "method", "TARJETA", "idempotencyKey", "cobro-3")).expect(200);
        assertThat(get(s.a, "/api/invoices/" + i).json().path("invoice").path("status").asString()).isEqualTo("PAGADA");
    }

    @Test
    void horasGastosYProvisionesNoSeConfunden() {
        Setup s = setup();
        UUID t = post(s.a, "/api/time-entries", obj("caseId", s.caseId, "workedOn", LocalDate.now().toString(), "minutes", 90, "activityType", "Estudio", "billable", true)).expect(200).id();
        UUID e = post(s.a, "/api/expenses", obj("caseId", s.caseId, "kind", "PROCURADOR", "treatment", "SUPLIDO", "description", "Derechos de procurador", "incurredOn", LocalDate.now().toString(), "amount", 80, "vatRate", 21, "billable", true)).expect(200).id();
        UUID r = post(s.a, "/api/retainers", obj("caseId", s.caseId, "concept", "Provisión inicial", "requestedAmount", 200)).expect(200).id();
        post(s.a, "/api/retainers/" + r + "/movements", obj("kind", "COBRO", "amount", 200, "idempotencyKey", "p1")).expect(200);
        Res eco = get(s.a, "/api/cases/" + s.caseId + "/economy").expect(200);
        assertThat(eco.json().path("retainerBalance").decimalValue()).isEqualByComparingTo("200");
        assertThat(eco.json().path("collected").decimalValue()).as("la provisión no es un ingreso").isEqualByComparingTo("0");
        assertThat(eco.json().path("timePending").decimalValue()).isEqualByComparingTo("150");
        UUID i = post(s.a, "/api/invoices/from-case", obj("caseId", s.caseId, "timeEntryIds", List.of(t), "expenseIds", List.of(e))).expect(200).id();
        Res inv = get(s.a, "/api/invoices/" + i);
        assertThat(money(inv, "invoice", "disbursements")).isEqualByComparingTo("80.00");
        assertThat(money(inv, "invoice", "vatAmount")).isEqualByComparingTo("31.50");
        assertThat(money(inv, "invoice", "total")).isEqualByComparingTo("239.00"); // 150 + 31,50 - 22,50 + 80
        post(s.a, "/api/invoices/from-case", obj("caseId", s.caseId, "timeEntryIds", List.of(t))).expect(422);
        delete(s.a, "/api/time-entries/" + t).expect(409);
        post(s.a, "/api/invoices/" + i + "/issue", obj()).expect(200);
        post(s.a, "/api/retainers/" + r + "/movements", obj("kind", "APLICACION_FACTURA", "amount", 201, "invoiceId", i, "idempotencyKey", "p2")).expect(422);
        post(s.a, "/api/retainers/" + r + "/movements", obj("kind", "APLICACION_FACTURA", "amount", 200, "invoiceId", i, "idempotencyKey", "p3")).expect(200);
        post(s.a, "/api/retainers/" + r + "/movements", obj("kind", "APLICACION_FACTURA", "amount", 200, "invoiceId", i, "idempotencyKey", "p3")).expect(200);
        assertThat(get(s.a, "/api/invoices/" + i).json().path("invoice").path("status").asString()).isEqualTo("PARCIAL");
        assertThat(get(s.a, "/api/retainers?caseId=" + s.caseId).json().get(0).path("balance").decimalValue()).isEqualByComparingTo("0");
        post(s.a, "/api/invoices/" + i + "/rectify", obj("reason", "Error en horas")).expect(200);
        assertThat(get(s.a, "/api/time-entries?pending=true").json().path("total").asInt()).as("las horas vuelven a estar pendientes").isEqualTo(1);
    }

    @Test
    void facturaVencidaPreparaRecordatorioSinEnviarlo() {
        Setup s = setup();
        UUID i = post(s.a, "/api/invoices", obj("clientId", s.client, "dueDate", LocalDate.now().plusDays(1).toString(), "lines", List.of(line("HONORARIOS", "Consulta", 1, 100, 21)))).expect(200).id();
        post(s.a, "/api/invoices/" + i + "/issue", obj()).expect(200);
        LocalDate later = LocalDate.now().plusDays(3);
        reminders.run(later);
        reminders.run(later);
        await(() -> get(s.a, "/api/automations/executions").json().findValuesAsString("event").contains("FACTURA_VENCIDA") && !get(s.a, "/api/automations/executions").json().findValuesAsString("status").contains("EN_CURSO"));
        List<String> st = tenants.inOrg(s.a.org(), s.a.id(), () -> db.list(String.class, "select status from messages"));
        assertThat(st).containsExactly("BORRADOR");
    }

    @Test
    void cuotaPeriodicaCreaBorradoresYExtractoProponeCobros() {
        Setup s = setup();
        post(s.a, "/api/recurring-fees", obj("clientId", s.client, "name", "Iguala mensual", "amount", 300, "period", "MENSUAL", "nextInvoiceOn", LocalDate.now().toString(), "vatRate", 21, "active", true)).expect(200);
        reminders.run(LocalDate.now());
        reminders.run(LocalDate.now());
        Res list = get(s.a, "/api/invoices").expect(200);
        assertThat(list.json().path("total").asInt()).isEqualTo(1);
        String id = list.json().path("items").get(0).path("id").asString();
        assertThat(list.json().path("items").get(0).path("status").asString()).isEqualTo("BORRADOR");
        String number = post(s.a, "/api/invoices/" + id + "/issue", obj()).expect(200).str("number");
        String csv = "Fecha;Concepto;Importe\r\n" + LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")) + ";TRANSF TALLERES NORTE " + number + ";318,00\r\n01/12/2026;RECIBO LUZ;-90,10\r\n";
        Res m = upload(s.a, "/api/invoices/reconcile", "file", "extracto.csv", csv.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1), null).expect(200);
        assertThat(m.json().size()).isEqualTo(1);
        assertThat(m.json().get(0).path("invoiceId").asString()).isEqualTo(id);
        assertThat(m.json().get(0).path("confidence").asString()).isEqualTo("ALTA");
        post(s.a, "/api/invoices/" + id + "/payments", obj("amount", 318, "method", "TRANSFERENCIA", "idempotencyKey", m.json().get(0).path("key").asString())).expect(200);
        assertThat(upload(s.a, "/api/invoices/reconcile", "file", "extracto.csv", csv.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1), null).json().get(0).path("confidence").asString()).isEqualTo("REGISTRADO");
    }

    /** 10 h de una persona y 5 de otra, 1.500 facturados y 300 de gastos: 1.200 de resultado, 80 por hora, repartidos dos a uno. */
    @Test
    void laRentabilidadRestaGastosYSeReparteSegunLasHoras() {
        Setup s = setup();
        Actor mate = actor(s.a.org(), "ADMIN");
        String today = LocalDate.now().toString(), q = "?from=" + LocalDate.now().withDayOfMonth(1) + "&to=" + today;
        post(s.a, "/api/time-entries", obj("caseId", s.caseId, "workedOn", today, "minutes", 600, "activityType", "Estudio", "billable", false)).expect(200);
        post(mate, "/api/time-entries", obj("caseId", s.caseId, "workedOn", today, "minutes", 300, "activityType", "Estudio", "billable", false)).expect(200);
        post(s.a, "/api/expenses", obj("caseId", s.caseId, "kind", "PERITO", "treatment", "GASTO", "description", "Perito", "incurredOn", today, "amount", 300, "billable", false)).expect(200);
        post(s.a, "/api/expenses", obj("caseId", s.caseId, "kind", "TASA", "treatment", "SUPLIDO", "description", "Tasa", "incurredOn", today, "amount", 50, "billable", true)).expect(200);
        UUID i = post(s.a, "/api/invoices", obj("clientId", s.client, "caseId", s.caseId, "lines", List.of(line("HONORARIOS", "Juicio", 1, 1500, 21)))).expect(200).id();
        post(s.a, "/api/invoices/" + i + "/issue", obj()).expect(200);

        Map<String, tools.jackson.databind.JsonNode> by = new java.util.HashMap<>();
        get(s.a, "/api/reports/economica" + q).expect(200).json().path("sections").forEach(x -> by.put(x.path("key").asString(), x.path("rows")));
        assertThat(numbers(by.get("profit_case").get(0))).containsExactly(1500, 300, 1200, 15, 80);
        assertThat(by.get("profit_lawyer").size()).isEqualTo(2);
        assertThat(numbers(by.get("profit_lawyer").get(0))).containsExactly(1000, 200, 800, 10, 80);
        assertThat(numbers(by.get("profit_lawyer").get(1))).containsExactly(500, 100, 400, 5, 80);
        assertThat(by.get("expenses").toString()).contains("Peritos", "Tasas");
        for (String f : List.of("pdf", "csv")) get(s.a, "/api/reports/economica/export" + q + "&format=" + f).expect(200);
        assertThat(get(actor(newOrg(), "ADMIN"), "/api/reports/economica" + q).expect(200).json().toString()).doesNotContain("Peritos");
    }

    private static List<Integer> numbers(tools.jackson.databind.JsonNode row) {
        List<Integer> l = new java.util.ArrayList<>();
        for (int i = 1; i < row.size(); i++) l.add(row.get(i).decimalValue().intValueExact());
        return l;
    }
}
