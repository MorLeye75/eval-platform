package sn.ept.eval.security.jwt;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import sn.ept.eval.security.CookieJeton;
import sn.ept.eval.security.services.RevocationJetonsService;
import sn.ept.eval.security.services.UserDetailsServiceImpl;

import java.io.IOException;

public class AuthTokenFilter extends OncePerRequestFilter {
    private static final Logger logger = LoggerFactory.getLogger(AuthTokenFilter.class);

    private final JwtUtils jwtUtils;
    private final UserDetailsServiceImpl userDetailsService;
    private final RevocationJetonsService revocationJetonsService;
    private final CookieJeton cookieJeton;

    public AuthTokenFilter(JwtUtils jwtUtils, UserDetailsServiceImpl userDetailsService,
                           RevocationJetonsService revocationJetonsService, CookieJeton cookieJeton) {
        this.jwtUtils = jwtUtils;
        this.userDetailsService = userDetailsService;
        this.revocationJetonsService = revocationJetonsService;
        this.cookieJeton = cookieJeton;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        try {
            String jwt = parseJwt(request);
            boolean depuisCookie = false;
            if (jwt == null) {
                jwt = cookieJeton.lire(request);
                depuisCookie = jwt != null;
            }
            // Jeton d'une session fermée par la déconnexion : refusé jusqu'à son expiration (DS-14)
            if (jwt != null && jwtUtils.validateJwtToken(jwt)
                    && !revocationJetonsService.estRevoque(jwtUtils.lireJeton(jwt).jti())) {
                String username = jwtUtils.getUserNameFromJwtToken(jwt);

                UserDetails userDetails = userDetailsService.loadUserByUsername(username);
                // Un compte désactivé après l'émission du jeton ne doit plus être authentifié
                // Un mot de passe provisoire attribué depuis l'émission du jeton révoque la session (DS-16)
                if (userDetails.isEnabled() && !emisAvantChangementDeMotDePasse(jwt, userDetails)) {
                    UsernamePasswordAuthenticationToken authentication =
                            new UsernamePasswordAuthenticationToken(
                                    userDetails,
                                    null,
                                    userDetails.getAuthorities()
                            );
                    authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));

                    SecurityContextHolder.getContext().setAuthentication(authentication);
                    // Les routes publiques (connexion, lien de réinitialisation) restent joignables même si un
                    // cookie de session est déjà présent : Postman et les tests d'API gardent ce cookie.
                    if (depuisCookie && mutationSansEnTeteNavigateur(request) && !routePublique(request)) {
                        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                        response.setContentType("application/problem+json;charset=UTF-8");
                        response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"Forbidden\",\"status\":403,"
                                + "\"code\":\"ORIGINE_REFUSEE\","
                                + "\"detail\":\"Requête refusée : en-tête du navigateur manquant.\"}");
                        return;
                    }
                    if (motDePasseProvisoireRefuse(request, userDetails)) {
                        refuserMotDePasseProvisoire(response);
                        return;
                    }
                }
            }
        } catch (Exception e) {
            logger.error("Impossible de définir l'authentification de l'utilisateur: {}", e.getMessage());
        }

        filterChain.doFilter(request, response);
    }

    /** Mot de passe provisoire : seuls /auth/** et /profil/** (pour le changer) restent accessibles. */
    private boolean motDePasseProvisoireRefuse(HttpServletRequest request, UserDetails userDetails) {
        if (!(userDetails instanceof sn.ept.eval.security.services.UserDetailsImpl d) || !d.isMotDePasseProvisoire()) return false;
        String chemin = request.getRequestURI().substring(request.getContextPath().length());
        return !(chemin.startsWith("/auth/") || chemin.equals("/profil") || chemin.startsWith("/profil/"));
    }

    private void refuserMotDePasseProvisoire(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/problem+json;charset=UTF-8");
        response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"Forbidden\",\"status\":403,"
                + "\"code\":\"MOT_DE_PASSE_A_CHANGER\","
                + "\"detail\":\"Vous devez d'abord remplacer votre mot de passe provisoire (profil).\"}");
    }

    private boolean emisAvantChangementDeMotDePasse(String jwt, UserDetails userDetails) {
        if (!(userDetails instanceof sn.ept.eval.security.services.UserDetailsImpl d) || d.getMotDePasseModifieLe() == null) return false;
        // iat est à la seconde : un jeton émis dans la seconde du changement (connexion qui suit) reste valable
        return jwtUtils.lireJeton(jwt).emisLe().isBefore(d.getMotDePasseModifieLe().truncatedTo(java.time.temporal.ChronoUnit.SECONDS));
    }

    /** Cookie de session : une mutation doit venir du front, pas d'un formulaire d'un autre site. */
    private boolean mutationSansEnTeteNavigateur(HttpServletRequest request) {
        String methode = request.getMethod();
        if ("GET".equals(methode) || "HEAD".equals(methode) || "OPTIONS".equals(methode)) return false;
        return !CookieJeton.VALEUR_NAVIGATEUR.equals(request.getHeader(CookieJeton.EN_TETE_NAVIGATEUR));
    }

    private boolean routePublique(HttpServletRequest request) {
        String chemin = request.getRequestURI().substring(request.getContextPath().length());
        return chemin.equals("/auth/login")
                || chemin.equals("/auth/mot-de-passe-oublie")
                || chemin.equals("/auth/reinitialiser-mot-de-passe");
    }

    private String parseJwt(HttpServletRequest request) {
        String headerAuth = request.getHeader("Authorization");

        if (StringUtils.hasText(headerAuth) && headerAuth.startsWith("Bearer ")) {
            return headerAuth.substring(7);
        }

        return null;
    }
}
