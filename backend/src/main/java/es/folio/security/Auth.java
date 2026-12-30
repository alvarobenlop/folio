package es.folio.security;

import es.folio.common.ApiException;
import java.util.Collection;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

public final class Auth {
    private Auth() {}

    public static CurrentUser user() {
        return find().orElseThrow(() -> ApiException.forbidden("Sesión no válida"));
    }

    public static Optional<CurrentUser> find() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        return a instanceof Token t ? Optional.of(t.user) : Optional.empty();
    }

    public static boolean can(String permission) {
        return user().has(permission);
    }

    public static void require(String permission) {
        if (!can(permission)) throw ApiException.forbidden("Su perfil no tiene permiso para esta operación");
    }

    /** Identidad para procesos propios (carga de demostración) que reutilizan los servicios con sus reglas. */
    public static <T> T as(CurrentUser u, Supplier<T> work) {
        var ctx = SecurityContextHolder.getContext();
        Authentication previous = ctx.getAuthentication();
        ctx.setAuthentication(token(u, false));
        try {
            return work.get();
        } finally {
            ctx.setAuthentication(previous);
        }
    }

    static Token token(CurrentUser u, boolean mfaPending) {
        return new Token(u, mfaPending);
    }

    /** Ejecuta con la misma identidad pero otro origen (IA, MCP) para que quede reflejado en auditoría. */
    public static <T> T withOrigin(String origin, Supplier<T> work) {
        var ctx = SecurityContextHolder.getContext();
        Authentication previous = ctx.getAuthentication();
        ctx.setAuthentication(token(user().withOrigin(origin), false));
        try {
            return work.get();
        } finally {
            ctx.setAuthentication(previous);
        }
    }

    static final class Token extends AbstractAuthenticationToken {
        final transient CurrentUser user;

        Token(CurrentUser user, boolean mfaPending) {
            super(authorities(user, mfaPending));
            this.user = user;
            setAuthenticated(true);
        }

        private static Collection<? extends GrantedAuthority> authorities(CurrentUser u, boolean mfaPending) {
            if (mfaPending) return java.util.List.of(new SimpleGrantedAuthority("mfa.pending"));
            return Stream.concat(u.permissions().stream(), Stream.of("session", u.clientId() == null ? "staff" : "portal"))
                    .map(SimpleGrantedAuthority::new).toList();
        }

        @Override
        public Object getCredentials() {
            return "";
        }

        @Override
        public Object getPrincipal() {
            return user;
        }

        @Override
        public boolean equals(Object o) {
            return this == o;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(this);
        }
    }
}
