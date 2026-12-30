package es.folio.agenda;

import es.folio.common.Db;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Avisos internos. dedupe evita repetir el mismo aviso por mucho que se ejecute el proceso. */
@Service
@RequiredArgsConstructor
public class Notifications {
    private final Db db;

    public boolean send(UUID user, String type, String title, String body, String link, String dedupe) {
        if (user == null) return false;
        return db.run("insert into notifications (user_id, type, title, body, link, dedupe_key) values (:u, :t, :ti, :b, :l, :d) on conflict do nothing", "u", user, "t", type, "ti", title, "b", body, "l", link, "d", dedupe) > 0;
    }
}
