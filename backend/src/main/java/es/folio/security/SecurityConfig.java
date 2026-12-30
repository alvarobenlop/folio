package es.folio.security;

import es.folio.common.Db;
import es.folio.common.FolioProperties;
import es.folio.common.Json;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.annotation.AnnotationTemplateExpressionDefaults;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.header.writers.CrossOriginOpenerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.CrossOriginResourcePolicyHeaderWriter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.session.NullAuthenticatedSessionStrategy;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

@Configuration
@EnableMethodSecurity
class SecurityConfig {
    static final String CSP = "default-src 'self'; img-src 'self' data: blob:; style-src 'self' 'unsafe-inline'; font-src 'self'; connect-src 'self'; frame-src 'self' blob:; "
            + "object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'self'";

    @Bean
    static AnnotationTemplateExpressionDefaults templates() {
        return new AnnotationTemplateExpressionDefaults();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    /** No hay autenticación por usuario/contraseña de Spring: evita la cuenta por defecto. */
    @Bean
    UserDetailsService noUsers() {
        return name -> {
            throw new UsernameNotFoundException(name);
        };
    }

    /** Solo accesible en el puerto de gestión local. */
    @Bean
    @Order(1)
    SecurityFilterChain management(HttpSecurity http) throws Exception {
        return http.securityMatcher(EndpointRequest.toAnyEndpoint()).authorizeHttpRequests(a -> a.anyRequest().permitAll()).csrf(c -> c.disable()).build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain api(HttpSecurity http, Db db, RateLimiter limiter, FolioProperties props) throws Exception {
        CookieCsrfTokenRepository csrf = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrf.setCookieCustomizer(c -> c.secure(props.cookieSecure()).sameSite("Strict"));
        return http
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Sin sesión HTTP, Spring toma cada petición por un inicio de sesión y renovaría el testigo: con dos a la vez, la escritura fallaría.
                .csrf(c -> c.spa().csrfTokenRepository(csrf).sessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy()).ignoringRequestMatchers("/mcp", "/webhooks/**"))
                .requestCache(c -> c.disable()).formLogin(f -> f.disable()).httpBasic(b -> b.disable()).logout(l -> l.disable())
                .headers(h -> h.contentSecurityPolicy(c -> c.policyDirectives(CSP)).frameOptions(f -> f.sameOrigin())
                        .referrerPolicy(r -> r.policy(org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.SAME_ORIGIN))
                        .permissionsPolicyHeader(p -> p.policy("camera=(), microphone=(), geolocation=()"))
                        .crossOriginResourcePolicy(p -> p.policy(CrossOriginResourcePolicyHeaderWriter.CrossOriginResourcePolicy.SAME_ORIGIN)).crossOriginOpenerPolicy(p -> p.policy(CrossOriginOpenerPolicyHeaderWriter.CrossOriginOpenerPolicy.SAME_ORIGIN))
                        .httpStrictTransportSecurity(s -> s.maxAgeInSeconds(31536000).includeSubDomains(true)))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/api/auth/mfa").hasAuthority("mfa.pending")
                        .requestMatchers("/api/auth/session", "/api/auth/login", "/api/auth/logout", "/api/auth/password/forgot", "/api/auth/password/reset", "/api/auth/verify-email").permitAll()
                        .requestMatchers("/api/auth/**").hasAuthority("session")
                        .requestMatchers("/api/portal/**").hasAuthority("portal")
                        .requestMatchers("/api/files/**").hasAuthority("session")
                        .requestMatchers("/api/**").hasAuthority("staff")
                        .requestMatchers("/mcp", "/webhooks/**").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers(HttpMethod.GET, "/**").permitAll()
                        .anyRequest().denyAll())
                .exceptionHandling(e -> e
                        .authenticationEntryPoint((q, r, x) -> write(r, 401, "SESION_REQUERIDA", "Inicie sesión para continuar"))
                        .accessDeniedHandler((q, r, x) -> write(r, 403, "SIN_PERMISO", "Operación no permitida")))
                .addFilterBefore(new SessionFilter(db, limiter, props), UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    private static void write(HttpServletResponse r, int status, String code, String message) throws IOException {
        r.setStatus(status);
        r.setContentType(MediaType.APPLICATION_JSON_VALUE);
        r.setCharacterEncoding("UTF-8");
        r.getWriter().write(Json.write(Map.of("status", status, "code", code, "message", message, "fields", Map.of())));
    }
}
