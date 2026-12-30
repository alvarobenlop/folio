package es.folio;

import es.folio.common.FolioProperties;
import java.time.Clock;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableConfigurationProperties(FolioProperties.class)
@EnableScheduling
@EnableAsync
public class FolioApplication {
    static {
        // Las fechas jurídicas («hoy», vencimientos) son civiles españolas aunque el servidor esté en UTC.
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Madrid"));
    }

    public static void main(String[] args) {
        SpringApplication.run(FolioApplication.class, args);
    }

    /** Reloj inyectable: los vencimientos se prueban con fechas fijas. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
