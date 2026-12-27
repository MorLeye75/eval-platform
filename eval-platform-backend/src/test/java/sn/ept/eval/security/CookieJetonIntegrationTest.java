package sn.ept.eval.security;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import sn.ept.eval.model.Etudiant;
import sn.ept.eval.repository.PromotionRepository;
import sn.ept.eval.repository.UtilisateurRepository;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Session du navigateur : le jeton voyage dans un cookie HttpOnly. Les mutations authentifiées par ce cookie
 * exigent l'en-tête du front ; un client d'API continue d'utiliser Authorization: Bearer.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:cookie-jeton;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE")
@AutoConfigureMockMvc
class CookieJetonIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UtilisateurRepository utilisateurRepository;
    @Autowired private PromotionRepository promotionRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    private String email;

    @BeforeEach
    void compte() {
        email = "etu-cookie-" + UUID.randomUUID() + "@ept.sn";
        utilisateurRepository.save(new Etudiant("Test", "Cookie", email, passwordEncoder.encode("motDePasse1"),
                "ETU-" + UUID.randomUUID(), promotionRepository.findByNom("DIC2 Informatique").orElseThrow()));
    }

    @Test
    @DisplayName("La connexion pose un cookie HttpOnly ; /auth/me l'accepte sans en-tête Authorization")
    void cookiePoseEtLu() throws Exception {
        MvcResult connexion = mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"motDePasse\":\"motDePasse1\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString(CookieJeton.NOM + "=")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("HttpOnly")))
                .andReturn();

        Cookie cookie = cookieDe(connexion);
        mockMvc.perform(get("/auth/me").cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));
        mockMvc.perform(get("/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Mutation authentifiée par cookie sans l'en-tête du front : 403 ; avec l'en-tête : acceptée")
    void mutationCookieSansEnTete_Refusee() throws Exception {
        Cookie cookie = cookieDe(connexion());

        mockMvc.perform(post("/auth/logout").cookie(cookie))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ORIGINE_REFUSEE"));

        mockMvc.perform(post("/auth/logout").cookie(cookie)
                        .header(CookieJeton.EN_TETE_NAVIGATEUR, CookieJeton.VALEUR_NAVIGATEUR))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Max-Age=0")));

        mockMvc.perform(get("/auth/me").cookie(cookie)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Connexion et réinitialisation restent possibles avec un cookie déjà posé, sans l'en-tête du front")
    void routesPubliquesAvecCookie_Acceptees() throws Exception {
        Cookie cookie = cookieDe(connexion());

        mockMvc.perform(post("/auth/login").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"motDePasse\":\"motDePasse1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());

        mockMvc.perform(post("/auth/mot-de-passe-oublie").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\"}"))
                .andExpect(status().isAccepted());
    }

    @Test
    @DisplayName("Un client d'API avec Bearer n'a pas besoin de l'en-tête du navigateur")
    void bearerSansEnTeteNavigateur_Accepte() throws Exception {
        String jeton = JsonPath.read(connexion().getResponse().getContentAsString(), "$.token");
        mockMvc.perform(get("/auth/me").header("Authorization", "Bearer " + jeton))
                .andExpect(status().isOk());
        mockMvc.perform(post("/auth/logout").header("Authorization", "Bearer " + jeton))
                .andExpect(status().isNoContent());
    }

    private MvcResult connexion() throws Exception {
        return mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"motDePasse\":\"motDePasse1\"}"))
                .andExpect(status().isOk())
                .andReturn();
    }

    private static Cookie cookieDe(MvcResult resultat) {
        String setCookie = resultat.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).isNotBlank();
        String valeur = setCookie.substring((CookieJeton.NOM + "=").length());
        int fin = valeur.indexOf(';');
        if (fin >= 0) valeur = valeur.substring(0, fin);
        return new Cookie(CookieJeton.NOM, valeur);
    }
}
