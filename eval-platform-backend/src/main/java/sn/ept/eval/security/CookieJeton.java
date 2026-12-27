package sn.ept.eval.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Jeton de session du navigateur : cookie HttpOnly, illisible par un script de la page.
 * Les clients d'API (collection Postman, tests) continuent d'envoyer {@code Authorization: Bearer}.
 */
@Component
public class CookieJeton {

    public static final String NOM = "eval_jeton";
    /** En-tête exigé quand l'authentification vient du cookie, pour qu'un autre site ne puisse pas agir à la place de l'utilisateur. */
    public static final String EN_TETE_NAVIGATEUR = "X-Requested-With";
    public static final String VALEUR_NAVIGATEUR = "eval-platform";

    private final long expirationMs;

    public CookieJeton(@Value("${jwt.expiration-ms}") long expirationMs) {
        this.expirationMs = expirationMs;
    }

    public void poser(HttpServletRequest request, HttpServletResponse response, String jeton) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookie(request, jeton, Duration.ofMillis(expirationMs)).toString());
    }

    public void effacer(HttpServletRequest request, HttpServletResponse response) {
        response.addHeader(HttpHeaders.SET_COOKIE, cookie(request, "", Duration.ZERO).toString());
    }

    public String lire(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        for (Cookie cookie : cookies) {
            if (NOM.equals(cookie.getName()) && cookie.getValue() != null && !cookie.getValue().isBlank()) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private ResponseCookie cookie(HttpServletRequest request, String valeur, Duration duree) {
        String chemin = request.getContextPath();
        if (chemin == null || chemin.isBlank()) chemin = "/";
        return ResponseCookie.from(NOM, valeur)
                .httpOnly(true)
                .secure(request.isSecure())
                .sameSite("Lax")
                .path(chemin)
                .maxAge(duree)
                .build();
    }
}
