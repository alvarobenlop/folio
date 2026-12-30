package es.folio.unit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import es.folio.common.Crypto;
import es.folio.common.FolioProperties;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class CryptoTest {
    private static Crypto with(String key) {
        return new Crypto(new FolioProperties("http://localhost", key, true, 1, 1, false, 1, false, null, null, null, null, null));
    }

    private static String key() {
        return Base64.getEncoder().encodeToString(Crypto.randomBytes(32));
    }

    @Test
    void sinClaveValidaNoArranca() {
        assertThatThrownBy(() -> with(" ")).hasMessageContaining("APP_SECRET_KEY");
        assertThatThrownBy(() -> with(null)).hasMessageContaining("APP_SECRET_KEY");
        assertThatThrownBy(() -> with(Base64.getEncoder().encodeToString(new byte[16]))).hasMessageContaining("32 bytes");
        assertThatThrownBy(() -> with("C:/no es base64")).hasMessageContaining("APP_SECRET_KEY no es válida").hasMessageNotContaining("C:/").hasNoCause();
    }

    @Test
    void detectaContenidoManipuladoYClaveAjena() {
        Crypto c = with(key());
        byte[] sealed = c.encrypt("Expediente reservado".getBytes(StandardCharsets.UTF_8));
        assertThat(new String(c.decrypt(sealed), StandardCharsets.UTF_8)).isEqualTo("Expediente reservado");
        assertThat(c.encryptText("igual")).isNotEqualTo(c.encryptText("igual"));
        assertThatThrownBy(() -> with(key()).decrypt(sealed)).hasMessageContaining("manipulado");
        sealed[sealed.length - 1] ^= 1;
        assertThatThrownBy(() -> c.decrypt(sealed)).hasMessageContaining("manipulado");
    }

    @Test
    void laFirmaDependeDelTextoYDeLaClave() {
        Crypto c = with(key());
        String s = c.sign("archivo|1");
        assertThat(c.verify("archivo|1", s)).isTrue();
        assertThat(c.verify("archivo|2", s)).isFalse();
        assertThat(with(key()).verify("archivo|1", s)).isFalse();
    }
}
