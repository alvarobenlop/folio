package es.folio.tenant;

import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.datasource.DelegatingDataSource;

@Configuration
class TenantConfig {
    static final UUID NONE = new UUID(0, 0);

    @Bean
    @ConfigurationProperties("spring.datasource.hikari")
    HikariDataSource pool(DataSourceProperties props) {
        return props.initializeDataSourceBuilder().type(HikariDataSource.class).build();
    }

    @Bean
    @Primary
    DataSource dataSource(HikariDataSource pool) {
        return new TenantDataSource(pool);
    }

    /** Fija app.org_id / app.user_id / app.system en cada préstamo de conexión. */
    static class TenantDataSource extends DelegatingDataSource {
        TenantDataSource(DataSource target) {
            super(target);
        }

        @Override
        public Connection getConnection() throws SQLException {
            Connection c = super.getConnection();
            TenantContext.Scope s = TenantContext.get();
            try (PreparedStatement st = c.prepareStatement("select set_config('app.org_id', ?, false), set_config('app.user_id', ?, false), set_config('app.system', ?, false)")) {
                st.setString(1, s.orgId() == null ? "" : s.orgId().toString());
                st.setString(2, s.userId() == null ? "" : s.userId().toString());
                st.setString(3, s.system() ? "on" : "off");
                st.execute();
                return c;
            } catch (SQLException e) {
                c.close();
                throw e;
            }
        }
    }

    /** Segunda barrera: Hibernate añade org_id a todas las consultas de entidades. */
    @Bean
    HibernatePropertiesCustomizer tenantResolver() {
        CurrentTenantIdentifierResolver<UUID> resolver = new CurrentTenantIdentifierResolver<>() {
            @Override
            public UUID resolveCurrentTenantIdentifier() {
                UUID o = TenantContext.get().orgId();
                return o == null ? NONE : o;
            }

            @Override
            public boolean validateExistingCurrentSessions() {
                return false;
            }
        };
        return p -> p.put(AvailableSettings.MULTI_TENANT_IDENTIFIER_RESOLVER, resolver);
    }
}
