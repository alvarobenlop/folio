package es.folio;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.Map;

/** PostgreSQL 17 real sin Docker. Crea los dos roles de producción para que RLS se pruebe de verdad. */
public final class LocalPostgres {
    private LocalPostgres() {}

    public static EmbeddedPostgres start(Path dataDir, int port, Map<String, String> serverConfig) {
        try {
            var b = EmbeddedPostgres.builder().setLocaleConfig("encoding", "UTF8").setLocaleConfig("locale", "C").setServerConfig("timezone", "UTC");
            serverConfig.forEach(b::setServerConfig);
            if (port > 0) b.setPort(port);
            if (dataDir != null) {
                Files.createDirectories(dataDir);
                b.setDataDirectory(dataDir).setCleanDataDirectory(false);
            }
            EmbeddedPostgres pg = b.start();
            try (var c = pg.getPostgresDatabase().getConnection(); var st = c.createStatement()) {
                st.execute("do $$ begin if not exists (select 1 from pg_roles where rolname = 'folio_app') then create role folio_app login password 'local' nosuperuser nobypassrls nocreatedb nocreaterole; end if; end $$");
                var rs = st.executeQuery("select 1 from pg_database where datname = 'folio'");
                if (!rs.next()) st.execute("create database folio encoding 'UTF8' template template0");
            }
            return pg;
        } catch (IOException | SQLException e) {
            throw new IllegalStateException("No se pudo iniciar PostgreSQL embebido", e);
        }
    }

    public static Map<String, Object> properties(EmbeddedPostgres pg) {
        String url = "jdbc:postgresql://localhost:" + pg.getPort() + "/folio";
        return Map.of("spring.datasource.url", url, "spring.datasource.username", "folio_app", "spring.datasource.password", "local",
                "spring.flyway.url", url, "spring.flyway.user", "postgres", "spring.flyway.password", "");
    }
}
