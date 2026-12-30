package es.folio;

import es.folio.common.Crypto;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import org.springframework.boot.builder.SpringApplicationBuilder;

/**
 * Arranque local sin instalar nada: PostgreSQL embebido con datos persistentes en ./data y clave
 * de cifrado generada la primera vez. Se lanza con: mvnw spring-boot:test-run
 */
public class DevApplication {
    public static void main(String[] args) throws IOException {
        Path data = Path.of(System.getenv().getOrDefault("DEV_DATA_DIR", "data"));
        int pgPort = Integer.parseInt(System.getenv().getOrDefault("DEV_PG_PORT", "54329"));
        var pg = LocalPostgres.start(data.resolve("pg"), pgPort, Map.of("max_connections", "120", "shared_buffers", "512MB", "shared_preload_libraries", "pg_stat_statements"));
        Path key = data.resolve("dev-secret.key");
        if (!Files.exists(key)) Files.writeString(key, Base64.getEncoder().encodeToString(Crypto.randomBytes(32)));
        Map<String, Object> props = new HashMap<>(LocalPostgres.properties(pg));
        props.put("folio.secret-key", Files.readString(key).trim());
        props.put("folio.cookie-secure", "false");
        props.put("folio.storage.path", data.resolve("files").toString());
        props.put("folio.mail.outbox", data.resolve("outbox").toString());
        props.put("folio.ocr.command", "node," + java.nio.file.Path.of("../tools/ocr/ocr.mjs").toAbsolutePath().normalize());
        props.put("folio.seed-demo", System.getenv().getOrDefault("SEED_DEMO", "true"));
        // Contraseña común de los usuarios ficticios. Solo existe en este arranque local.
        props.put("DEMO_PASSWORD", System.getenv().getOrDefault("DEMO_PASSWORD", "Folio-Demo-2026"));
        props.put("server.address", "127.0.0.1");
        props.put("springdoc.api-docs.enabled", "true");
        props.put("springdoc.swagger-ui.enabled", "true");
        props.put("spring.web.resources.static-locations", System.getenv().getOrDefault("FRONTEND_DIST", "file:../frontend/dist/"));
        new SpringApplicationBuilder(FolioApplication.class).properties(props).initializers(c ->
                c.getEnvironment().getPropertySources().addFirst(new org.springframework.core.env.MapPropertySource("dev", props))).run(args);
        // Volumen para las pruebas de carga, después de crear los datos de demostración.
        String load = System.getenv("LOAD_DATA");
        if (load != null) try (var c = pg.getDatabase("postgres", "folio").getConnection(); var st = c.createStatement()) {
            st.execute(Files.readString(Path.of(load)));
            st.execute("create extension if not exists pg_stat_statements");
            System.out.println("Datos de carga preparados");
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException("No se han podido cargar los datos de carga", e);
        }
    }
}
