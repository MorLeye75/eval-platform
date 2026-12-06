package sn.ept.eval.service;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * V2 — Paramètres modifiables par l'administrateur, avec historique : la valeur choisie remplace celle du code ou du
 * déploiement, s'applique aussitôt (ici : le nombre d'échecs de connexion avant blocage) et chaque changement est tracé.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:parametres-systeme;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE")
@AutoConfigureMockMvc
@DirtiesContext
class ParametresSystemeIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private sn.ept.eval.repository.ParametreSystemeRepository parametreRepository;
    @Autowired private sn.ept.eval.repository.UtilisateurRepository utilisateurRepository;

    @Test
    @DisplayName("La configuration distingue les paramètres modifiables (clé, bornes) de ceux fixés par le code ou le déploiement")
    void parametresModifiablesAnnonces() throws Exception {
        String corps = configuration();
        Map<String, Object> echecs = parametre(corps, "Échecs de connexion avant blocage");
        assertThat(echecs.get("cle")).isEqualTo("CONNEXION_MAX_ECHECS");
        assertThat(echecs.get("modifiable")).isEqualTo(true);
        assertThat(echecs.get("min")).isEqualTo(3);
        assertThat(echecs.get("max")).isEqualTo(20);
        for (String libelle : List.of("Marge de tolérance après la fermeture", "Seuil de réussite", "Durée du blocage",
                "Fenêtre de comptage des échecs", "Copies notées avant d'afficher la moyenne de la promotion",
                "Collage signalé à partir de", "Délai pour réclamer après la publication")) {
            assertThat(parametre(corps, libelle).get("modifiable")).as(libelle).isEqualTo(true);
        }
        // Ce qui relève du déploiement (secrets, fournisseur d'IA, durée de session) reste en lecture seule
        assertThat(parametre(corps, "Durée de validité d'une session").get("modifiable")).isEqualTo(false);
        assertThat(parametre(corps, "Correction des questions ouvertes").get("modifiable")).isEqualTo(false);
    }

    @Test
    @DisplayName("Modifier un paramètre : appliqué aussitôt (blocage après 3 échecs), source ADMIN, historique avec motif et auteur")
    void modificationAppliqueeEtTracee() throws Exception {
        String admin = bearer("admin@ept.sn", "admin123");
        mockMvc.perform(put("/admin/configuration/parametres/CONNEXION_MAX_ECHECS").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"valeur\":3,\"motif\":\"Examen national : on durcit.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valeur").value("3"))
                .andExpect(jsonPath("$.source").value("ADMIN"));

        Map<String, Object> echecs = parametre(configuration(), "Échecs de connexion avant blocage");
        assertThat(echecs.get("valeur")).isEqualTo("3");
        assertThat(echecs.get("source")).isEqualTo("ADMIN");

        // Effet immédiat : le 4e essai est bloqué (adresse dédiée : les autres tests se connectent avec les comptes de démo)
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"blocage-parametre@ept.sn\",\"motDePasse\":\"faux-mot-de-passe\"}")).andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"blocage-parametre@ept.sn\",\"motDePasse\":\"faux-mot-de-passe\"}")).andExpect(status().isTooManyRequests());

        mockMvc.perform(get("/admin/configuration/historique").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].cle").value("CONNEXION_MAX_ECHECS"))
                .andExpect(jsonPath("$.content[0].libelle").value("Échecs de connexion avant blocage"))
                .andExpect(jsonPath("$.content[0].ancienneValeur").value(5))
                .andExpect(jsonPath("$.content[0].nouvelleValeur").value(3))
                .andExpect(jsonPath("$.content[0].motif").value("Examen national : on durcit."))
                .andExpect(jsonPath("$.content[0].auteur").isNotEmpty())
                .andExpect(jsonPath("$.content[0].modifieLe").exists());
    }

    @Test
    @DisplayName("Refus : hors bornes, sans motif, valeur inchangée (400), clé inconnue (404) ; rien n'est tracé")
    void modificationsRefusees() throws Exception {
        String admin = bearer("admin@ept.sn", "admin123");
        int avant = jdbcTemplate.queryForObject("select count(*) from historique_parametres", Integer.class);
        String url = "/admin/configuration/parametres/SEUIL_REUSSITE_SUR_20";
        for (String corps : List.of("{\"valeur\":21,\"motif\":\"Trop haut\"}", "{\"valeur\":-1,\"motif\":\"Négatif\"}",
                "{\"valeur\":12}", "{\"valeur\":12,\"motif\":\"  \"}", "{\"motif\":\"Sans valeur\"}",
                "{\"valeur\":10,\"motif\":\"Même valeur\"}")) {
            mockMvc.perform(put(url).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON).content(corps))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(put("/admin/configuration/parametres/JWT_SECRET").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"valeur\":1,\"motif\":\"Tentative\"}"))
                .andExpect(status().isNotFound());
        assertThat(jdbcTemplate.queryForObject("select count(*) from historique_parametres", Integer.class)).isEqualTo(avant);
    }

    @Test
    @DisplayName("Accès : seul l'administrateur modifie et lit l'historique (enseignant et étudiant 403, sans jeton 401)")
    void acces() throws Exception {
        for (String[] compte : List.of(new String[]{"prof@ept.sn", "prof123"}, new String[]{"etudiant@ept.sn", "etudiant123"})) {
            String jeton = bearer(compte[0], compte[1]);
            mockMvc.perform(put("/admin/configuration/parametres/SEUIL_REUSSITE_SUR_20").header("Authorization", jeton)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"valeur\":12,\"motif\":\"Essai\"}"))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/admin/configuration/historique").header("Authorization", jeton)).andExpect(status().isForbidden());
        }
        mockMvc.perform(get("/admin/configuration/historique")).andExpect(status().isUnauthorized());
    }

    private String configuration() throws Exception {
        return mockMvc.perform(get("/admin/configuration").header("Authorization", bearer("admin@ept.sn", "admin123")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private static Map<String, Object> parametre(String corps, String libelle) {
        List<Map<String, Object>> tous = JsonPath.read(corps, "$.sections[*].parametres[*]");
        return tous.stream().filter(p -> libelle.equals(p.get("libelle"))).findFirst()
                .orElseThrow(() -> new AssertionError("paramètre absent : " + libelle));
    }

    private String bearer(String email, String motDePasse) throws Exception {
        String reponse = mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"motDePasse\":\"" + motDePasse + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(reponse, "$.token");
    }

    @Test
    @DisplayName("Revue : un paramètre neuf s'insère toujours (jamais une mise à jour silencieuse) : une clé déjà prise donne un conflit")
    void insertionEtNonFusion() {
        sn.ept.eval.model.Utilisateur admin = utilisateurRepository.findByEmail("admin@ept.sn").orElseThrow();
        String cle = "CLE_ESSAI_" + System.nanoTime();
        parametreRepository.saveAndFlush(new sn.ept.eval.model.ParametreSysteme(cle, 4, java.time.LocalDateTime.now(), admin));
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        parametreRepository.saveAndFlush(new sn.ept.eval.model.ParametreSysteme(cle, 9, java.time.LocalDateTime.now(), admin)))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThat(jdbcTemplate.queryForObject("select valeur from parametres_systeme where cle = ?", Integer.class, cle)).isEqualTo(4);
        jdbcTemplate.update("delete from parametres_systeme where cle = ?", cle);
    }

    @Autowired private ParametresSystemeService parametresService;

    @Test
    @DisplayName("Revue : moyenne de promotion à partir de 3 copies au moins (anonymat) ; une valeur plus basse déjà enregistrée est ramenée à 3")
    void anonymatDeLaMoyenne() throws Exception {
        String admin = bearer("admin@ept.sn", "admin123");
        mockMvc.perform(put("/admin/configuration/parametres/COPIES_MIN_MOYENNE_PROMO").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"valeur\":2,\"motif\":\"Petite promotion\"}"))
                .andExpect(status().isBadRequest());
        sn.ept.eval.model.Utilisateur adm = utilisateurRepository.findByEmail("admin@ept.sn").orElseThrow();
        jdbcTemplate.update("delete from parametres_systeme where cle = 'COPIES_MIN_MOYENNE_PROMO'");
        jdbcTemplate.update("insert into parametres_systeme (cle, valeur, modifie_le, modifie_par_id) values ('COPIES_MIN_MOYENNE_PROMO', 1, ?, ?)",
                java.time.LocalDateTime.now(), adm.getId());
        // Changement enregistré hors service : le cache est vidé par une modification d'un autre paramètre
        mockMvc.perform(put("/admin/configuration/parametres/SEUIL_REUSSITE_SUR_20").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"valeur\":11,\"motif\":\"Essai\"}"))
                .andExpect(status().isOk());
        try {
            assertThat(parametresService.valeur(sn.ept.eval.model.enums.ParametreModifiable.COPIES_MIN_MOYENNE_PROMO)).isEqualTo(3);
        } finally {
            jdbcTemplate.update("delete from parametres_systeme where cle in ('COPIES_MIN_MOYENNE_PROMO', 'SEUIL_REUSSITE_SUR_20')");
        }
    }
}
