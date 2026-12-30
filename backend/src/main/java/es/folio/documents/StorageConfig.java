package es.folio.documents;

import es.folio.common.ApiException;
import es.folio.common.Crypto;
import es.folio.common.FolioProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.checksums.RequestChecksumCalculation;
import software.amazon.awssdk.core.checksums.ResponseChecksumValidation;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

/** Disco local o cualquier servicio compatible con S3. En ambos casos el contenido se cifra antes de salir de la aplicación. */
@Slf4j
@Configuration
public class StorageConfig {
    @Bean
    Storage storage(FolioProperties props, Crypto crypto) {
        FolioProperties.Storage s = props.storage();
        return encrypted("s3".equalsIgnoreCase(s.type()) ? new S3(client(s), s.s3Bucket()) : new Local(Path.of(s.path())), crypto);
    }

    static S3Client client(FolioProperties.Storage s) {
        if (s.s3Bucket() == null || s.s3Bucket().isBlank()) throw new IllegalStateException("STORAGE_TYPE=s3 requiere S3_BUCKET");
        // Las sumas de comprobación opcionales de AWS no las entienden todos los servicios compatibles. El cifrado autenticado ya detecta cualquier alteración.
        var b = S3Client.builder().requestChecksumCalculation(RequestChecksumCalculation.WHEN_REQUIRED).responseChecksumValidation(ResponseChecksumValidation.WHEN_REQUIRED)
                .region(Region.of(s.s3Region())).httpClient(UrlConnectionHttpClient.create())
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(s.s3AccessKey(), s.s3SecretKey())));
        if (s.s3Endpoint() != null && !s.s3Endpoint().isBlank()) b.endpointOverride(URI.create(s.s3Endpoint())).forcePathStyle(true);
        return b.build();
    }

    static Storage encrypted(Storage inner, Crypto crypto) {
        return new Storage() {
            @Override
            public void put(String key, byte[] content) {
                inner.put(key, crypto.encrypt(content));
            }

            @Override
            public byte[] get(String key) {
                return crypto.decrypt(inner.get(key));
            }

            @Override
            public void delete(String key) {
                inner.delete(key);
            }
        };
    }

    record Local(Path root) implements Storage {
        private Path path(String key) {
            Path p = root.resolve(key).normalize();
            if (!p.startsWith(root.normalize())) throw new IllegalStateException("Clave de almacenamiento no válida");
            return p;
        }

        @Override
        public void put(String key, byte[] content) {
            try {
                Path p = path(key);
                Files.createDirectories(p.getParent());
                Path tmp = Files.createTempFile(p.getParent(), "up", ".tmp");
                Files.write(tmp, content);
                Files.move(tmp, p, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Override
        public byte[] get(String key) {
            try {
                return Files.readAllBytes(path(key));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Override
        public void delete(String key) {
            try {
                Files.deleteIfExists(path(key));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    record S3(S3Client client, String bucket) implements Storage {
        @Override
        public void put(String key, byte[] content) {
            reach(() -> client.putObject(r -> r.bucket(bucket).key(key).contentType("application/octet-stream"), RequestBody.fromBytes(content)));
        }

        @Override
        public byte[] get(String key) {
            return reach(() -> client.getObjectAsBytes(r -> r.bucket(bucket).key(key)).asByteArray());
        }

        @Override
        public void delete(String key) {
            reach(() -> client.deleteObject(r -> r.bucket(bucket).key(key)));
        }

        /** El SDK ya ha reintentado. La persona recibe un aviso claro y el detalle queda en el registro. */
        private static <T> T reach(Supplier<T> call) {
            try {
                return call.get();
            } catch (SdkException e) {
                log.error("Almacén de documentos no disponible: {}", e.getMessage());
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ALMACEN", "El almacén de documentos no responde. Inténtelo en unos minutos", Map.of());
            }
        }
    }
}
