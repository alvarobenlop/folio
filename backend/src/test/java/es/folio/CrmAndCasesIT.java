package es.folio;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class CrmAndCasesIT extends IntegrationTest {
    @Test
    void altaDeClienteYExpedienteConReferenciaCorrelativa() {
        Actor a = actor(newOrg(), "ADMIN");
        UUID c = newClient(a, "Lucía", "Ferrer Olmo");
        assertThat(get(a, "/api/clients?q=lucia ferrer").expect(200).json().path("total").asInt()).isEqualTo(1);
        UUID k = newCase(a, c, "Reclamación de cantidad");
        Res d = get(a, "/api/cases/" + k).expect(200);
        assertThat(d.json().path("case").path("reference").asString()).matches("\\d{4}/001");
        assertThat(d.json().path("case").path("clientName").asString()).isEqualTo("Lucía Ferrer Olmo");
    }

    @Test
    void rechazaNifIncorrectoYDuplicado() {
        Actor a = actor(newOrg(), "ADMIN");
        var in = obj("kind", "PERSONA_FISICA", "firstName", "Ana", "lastName", "Soto", "taxId", "12345678A");
        assertThat(post(a, "/api/clients", in).expect(422).json().path("fields").has("taxId")).isTrue();
        in.put("taxId", "12345678-Z");
        post(a, "/api/clients", in).expect(200);
        var dup = obj("kind", "PERSONA_FISICA", "firstName", "Otro", "lastName", "Nombre", "taxId", "12345678Z");
        // Un NIF repetido se explica como duplicado, no como conflicto de intereses.
        var res = post(a, "/api/clients", dup).expect(409);
        assertThat(res.str("code")).isEqualTo("CONFLICTO");
        assertThat(res.json().path("fields").has("taxId")).isTrue();
    }

    @Test
    void conflictoDeInteresesDetieneElAltaHastaQueAlguienAutorizadoDecide() {
        Actor a = actor(newOrg(), "ADMIN");
        UUID c1 = newClient(a, "Marta", "Ibáñez Roca");
        UUID c2 = newClient(a, "Pedro", "Salas Vidal");
        var body = obj("title", "Desahucio", "clientId", c2, "areaId", area(a), "responsibleId", a.id(), "parties", List.of(obj("kind", "CONTRARIO", "name", "Marta Ibañez")));
        Res r = post(a, "/api/cases", body).expect(409);
        assertThat(r.str("code")).isEqualTo("CONFLICTO_INTERESES");
        String check = r.json().path("fields").path("checkId").asString();
        Res detail = get(a, "/api/conflicts/" + check).expect(200);
        assertThat(detail.json().path("matches").get(0).path("sourceId").asString()).isEqualTo(c1.toString());
        body.put("conflictCheckId", check);
        post(a, "/api/cases", body).expect(409);
        post(a, "/api/conflicts/" + check + "/decision", obj("authorize", true, "notes", "")).expect(422);
        post(a, "/api/conflicts/" + check + "/decision", obj("authorize", true, "notes", "Homonimia comprobada con el DNI")).expect(200);
        // La autorización no sirve para otras personas distintas de las comprobadas.
        var other = obj("title", "Desahucio", "clientId", c2, "areaId", area(a), "responsibleId", a.id(), "conflictCheckId", check, "parties", List.of(obj("kind", "CONTRARIO", "name", "Otra Persona Distinta")));
        assertThat(post(a, "/api/cases", other).expect(409).str("code")).isEqualTo("CONFLICTO_DESACTUALIZADO");
        post(a, "/api/cases", body).expect(200);
    }

    /** Una comprobación hecha con otro papel, o apartando a un cliente, no sirve para saltarse el aviso. */
    /** Cada vía por la que una persona puede chocar con el despacho, y las que no deben alarmar. */
    @Test
    void reconoceCadaTipoDeCoincidenciaYDescartaLasAjenas() {
        Actor a = actor(newOrg(), "ADMIN");
        UUID firm = post(a, "/api/clients", obj("kind", "PERSONA_JURIDICA", "legalName", "Astilleros Bermúdez, S.A.", "taxId", "B12345674")).expect(200).id();
        post(a, "/api/contacts", obj("clientId", firm, "kind", "REPRESENTANTE", "name", "Leandro Quiroga Paz")).expect(200);
        post(a, "/api/contacts", obj("clientId", firm, "kind", "EMPRESA_VINCULADA", "name", "Varadero Norte Logística")).expect(200);
        post(a, "/api/cases", obj("title", "Contra Obdulia", "clientId", firm, "areaId", area(a), "responsibleId", a.id(), "parties", List.of(obj("kind", "CONTRARIO", "name", "Obdulia Ferreiro Mata", "taxId", "12345678Z")))).expect(200);
        record Case(String role, String name, String tax, String relation, Boolean exact) {}
        for (Case c : List.of(new Case("CONTRARIO", "Astilleros Bermúdez, S.A.", null, "Cliente del despacho", true), new Case("CONTRARIO", "ASTILLEROS BERMUDES", null, "Cliente del despacho", false), new Case("CONTRARIO", "Nombre Distinto", "B12345674", "Cliente del despacho", true),
                new Case("CONTRARIO", "Leandro Quiroga Paz", null, "Representante de Astilleros", true), new Case("CONTRARIO", "Varadero Norte", null, "Empresa vinculada a Astilleros", false), new Case("CLIENTE", "Obdulia Ferreiro Mata", null, "Contra Obdulia", null),
                new Case("CLIENTE", "Otra Grafía Total", "12345678Z", "", true))) {
            JsonNode m = post(a, "/api/conflicts", obj("context", "EXPEDIENTE", "subject", c.name, "terms", List.of(obj("role", c.role, "name", c.name, "taxId", c.tax)))).expect(200).json().path("matches");
            assertThat(m.size()).as(c.toString()).isPositive();
            if (c.exact != null) assertThat(m.path(0).path("exact").asBoolean()).as(c.toString()).isEqualTo(c.exact);
            if (!c.relation.equals("Contra Obdulia")) assertThat(m.path(0).path("relation").asString()).as(c.toString()).contains(c.relation);
        }
        // Compartir un apellido o una palabra corriente no basta.
        for (String name : List.of("Benigna Paz Tomé", "Logística del Sur", "Mateo Ruiz"))
            assertThat(post(a, "/api/conflicts", obj("context", "EXPEDIENTE", "subject", name, "terms", List.of(obj("role", "CONTRARIO", "name", name)))).expect(200).str("status")).as(name).isEqualTo("SIN_COINCIDENCIAS");
        // La decisión deja nombre, motivo y fecha, y no se puede tomar dos veces.
        UUID check = post(a, "/api/conflicts", obj("context", "EXPEDIENTE", "subject", "x", "terms", List.of(obj("role", "CONTRARIO", "name", "Astilleros Bermúdez, S.A.")))).expect(200).id();
        post(a, "/api/conflicts/" + check + "/decision", obj("authorize", false, "notes", "Es cliente en activo")).expect(200);
        post(a, "/api/conflicts/" + check + "/decision", obj("authorize", true, "notes", "Cambio de opinión")).expect(409);
        JsonNode d = get(a, "/api/conflicts/" + check).expect(200).json();
        assertThat(d.path("status").asString()).isEqualTo("RECHAZADO");
        assertThat(d.path("decisionNotes").asString()).isEqualTo("Es cliente en activo");
        assertThat(d.path("decidedByName").asString()).isNotBlank();
        assertThat(d.path("decidedAt").asString()).isNotBlank();
        post(actor(a.org(), "COLABORADOR"), "/api/conflicts/" + check + "/decision", obj("authorize", true, "notes", "Sin permiso")).expect(403);
    }

    @Test
    void unaComprobacionSesgadaNoAbreLaPuerta() {
        Actor a = actor(newOrg(), "ADMIN");
        UUID c = newClient(a, "Lidia", "Montero Paz");
        post(a, "/api/cases", obj("title", "Contra Gaspar", "clientId", c, "areaId", area(a), "responsibleId", a.id(), "parties", List.of(obj("kind", "CONTRARIO", "name", "Gaspar Ulloa Neira")))).expect(200);
        Res wrongRole = post(a, "/api/conflicts", obj("context", "CLIENTE", "subject", "Gaspar", "terms", List.of(obj("role", "CONTRARIO", "name", "Gaspar Ulloa Neira")))).expect(200);
        assertThat(wrongRole.str("status")).isEqualTo("SIN_COINCIDENCIAS");
        var client = obj("kind", "PERSONA_FISICA", "firstName", "Gaspar", "lastName", "Ulloa Neira", "conflictCheckId", wrongRole.id());
        assertThat(post(a, "/api/clients", client).expect(409).str("code")).isEqualTo("CONFLICTO_DESACTUALIZADO");
        client.remove("conflictCheckId");
        Res stopped = post(a, "/api/clients", client).expect(409);
        assertThat(stopped.str("code")).isEqualTo("CONFLICTO_INTERESES");
        assertThat(get(a, "/api/clients?q=Gaspar").json().path("total").asInt()).isZero();
        // Lo mismo apartando de la búsqueda al cliente con el que choca.
        UUID d = newClient(a, "Noa", "Requena Sil");
        Res hidden = post(a, "/api/conflicts", obj("context", "EXPEDIENTE", "subject", "x", "excludeClientId", c, "terms", List.of(obj("role", "CONTRARIO", "name", "Lidia Montero Paz")))).expect(200);
        var kase = obj("title", "Contra Lidia", "clientId", d, "areaId", area(a), "responsibleId", a.id(), "conflictCheckId", hidden.id(), "parties", List.of(obj("kind", "CONTRARIO", "name", "Lidia Montero Paz")));
        assertThat(post(a, "/api/cases", kase).expect(409).str("code")).isEqualTo("CONFLICTO_DESACTUALIZADO");
    }

    @Test
    void numeracionSinHuecosNiDuplicadosEnConcurrencia() throws Exception {
        Actor a = actor(newOrg(), "ADMIN");
        UUID c = newClient(a, "Elena", "Prado Gil");
        try (var pool = Executors.newFixedThreadPool(12)) {
            List<Callable<UUID>> jobs = java.util.stream.IntStream.range(0, 24).<Callable<UUID>>mapToObj(i -> () -> newCase(a, c, "Asunto " + i)).toList();
            for (var f : pool.invokeAll(jobs)) f.get();
        }
        List<Integer> n = tenants.inOrg(a.org(), a.id(), () -> db.list(Integer.class, "select number from cases order by number"));
        assertThat(n).containsExactlyElementsOf(java.util.stream.IntStream.rangeClosed(1, 24).boxed().toList());
    }

    @Test
    void edicionConVersionAntiguaSeRechaza() {
        Actor a = actor(newOrg(), "ADMIN");
        UUID c = newClient(a, "Iván", "Mora Luz");
        var in = obj("kind", "PERSONA_FISICA", "firstName", "Iván", "lastName", "Mora Paz", "version", 0);
        put(a, "/api/clients/" + c, in).expect(200);
        assertThat(put(a, "/api/clients/" + c, in).expect(409).str("code")).isEqualTo("VERSION_ANTIGUA");
    }
}
