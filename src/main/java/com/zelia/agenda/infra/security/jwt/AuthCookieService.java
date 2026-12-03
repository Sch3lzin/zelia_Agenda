package com.zelia.agenda.infra.security.jwt;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class AuthCookieService {

    public static final String NOME = "zelia_session";

    private static final Duration VALIDADE = Duration.ofHours(2);

    private final boolean secure;
    private final String sameSite;

    public AuthCookieService(@Value("${app.cookie.secure:true}") boolean secure,
                             @Value("${app.cookie.same-site:Lax}") String sameSite) {
        this.secure = secure;
        this.sameSite = sameSite;
    }

    public ResponseCookie criar(String token) {
        return base(token).maxAge(VALIDADE).build();
    }

    /** Cookie vazio com Max-Age=0: o navegador apaga o cookie existente. */
    public ResponseCookie limpar() {
        return base("").maxAge(Duration.ZERO).build();
    }

    private ResponseCookie.ResponseCookieBuilder base(String valor) {
        return ResponseCookie.from(NOME, valor)
                .httpOnly(true)
                .secure(secure)
                .sameSite(sameSite)
                .path("/");
    }
}