package sn.ept.eval.service;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import sn.ept.eval.model.Etudiant;
import sn.ept.eval.model.Evaluation;
import sn.ept.eval.model.Promotion;
import sn.ept.eval.repository.EvaluationRepository;
import sn.ept.eval.repository.PromotionRepository;
import sn.ept.eval.repository.UtilisateurRepository;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * V2 — Anti-triche renforcé, de bout en bout sur H2 : une seule session active par copie (la plus récente gagne, la
 * reprise ailleurs est signalée), collage venu de l'extérieur et écran étendu signalés, plein écran exigé annoncé.
 * Toujours des indices pour l'enseignant, jamais une sanction automatique.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:anti-triche-v2;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE")
@AutoConfigureMockMvc
class AntiTricheV2IntegrationTest {

    private static final String SESSION = "X-Session-Passation";

    @Autowired private MockMvc mockMvc;
    @Autowired private EvaluationRepository evaluationRepository;
    @Autowired private PromotionRepository promotionRepository;
    @Autowired private UtilisateurRepository utilisateurRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbcTemplate;

    private String jeton;
    private Long evaluationId;

    @BeforeEach
    void etudiantNeuf() throws Exception {
        String email = "etu-at-" + UUID.randomUUID() + "@ept.sn";
        Promotion dic2 = promotionRepository.findByNom("DIC2 Informatique").orElseThrow();
        utilisateurRepository.save(new Etudiant("Test", "AntiTriche", email, passwordEncoder.encode("motDePasse"),
                "ETU-" + UUID.randomUUID(), dic2));
        jeton = bearer(email, "motDePasse");
        evaluationId = evaluationRepository.findAll().stream().filter(e -> e.getTitre().contains("QCM")).findFirst()
                .orElseThrow().getId();
    }

    @Test
    @DisplayName("Session unique : un rechargement garde la session ; une ouverture ailleurs la remplace, est signalée, et l'ancien onglet est refusé (409 SESSION_REMPLACEE)")
    void uneSeuleSessionActive() throws Exception {
        String premiere = JsonPath.read(demarrer(null), "$.sessionPassation");
        assertThat(premiere).isNotBlank();
        Long copieId = ((Number) JsonPath.read(demarrer(premiere), "$.id")).longValue();
        assertThat((String) JsonPath.read(demarrer(premiere), "$.sessionPassation")).as("F5 : même onglet").isEqualTo(premiere);
        assertThat(alertes(copieId, "SESSION_MULTIPLE")).isZero();

        // Autre onglet ou autre appareil : pas d'identifiant de session -> nouvelle session, alerte
        String seconde = JsonPath.read(demarrer(null), "$.sessionPassation");
        assertThat(seconde).isNotBlank().isNotEqualTo(premiere);
        assertThat(alertes(copieId, "SESSION_MULTIPLE")).isEqualTo(1);

        mockMvc.perform(avecSession(put("/soumissions/" + copieId + "/sauvegarder"), premiere)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reponses\":[]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SESSION_REMPLACEE"));
        mockMvc.perform(avecSession(post("/soumissions/" + copieId + "/soumettre"), premiere))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SESSION_REMPLACEE"));

        mockMvc.perform(avecSession(put("/soumissions/" + copieId + "/sauvegarder"), seconde)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reponses\":[]}"))
                .andExpect(status().isOk());
        mockMvc.perform(avecSession(post("/soumissions/" + copieId + "/soumettre"), seconde))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Collage venu de l'extérieur : signalé à partir du seuil (30 caractères par défaut), une alerte modérée avec la longueur, jamais le texte")
    void collageExterne() throws Exception {
        Long copieId = ((Number) JsonPath.read(demarrer(null), "$.id")).longValue();
        assertThat((Integer) JsonPath.read(demarrer(null), "$.seuilCollage")).isEqualTo(30);

        signaler(copieId, "{\"type\":\"COLLAGE_EXTERNE\",\"longueur\":12}").andExpect(jsonPath("$.signale").value(false));
        signaler(copieId, "{\"type\":\"COLLAGE_EXTERNE\",\"longueur\":240}").andExpect(jsonPath("$.signale").value(true));

        List<Map<String, Object>> lignes = jdbcTemplate.queryForList(
                "select niveau, description from alertes_anti_triche where soumission_id = ? and type = 'COLLAGE_EXTERNE'", copieId);
        assertThat(lignes).hasSize(1);
        assertThat(lignes.get(0).get("NIVEAU")).isEqualTo("MODERE");
        assertThat((String) lignes.get(0).get("DESCRIPTION")).contains("240 caractères");
    }

    @Test
    @DisplayName("Écran étendu (second écran) : une seule alerte par copie, même signalé plusieurs fois")
    void ecranEtendu() throws Exception {
        Long copieId = ((Number) JsonPath.read(demarrer(null), "$.id")).longValue();
        signaler(copieId, "{\"type\":\"ECRAN_ETENDU\"}").andExpect(jsonPath("$.signale").value(true));
        signaler(copieId, "{\"type\":\"ECRAN_ETENDU\"}").andExpect(jsonPath("$.signale").value(false));
        assertThat(alertes(copieId, "ECRAN_ETENDU")).isEqualTo(1);
    }

    @Test
    @DisplayName("Signalement inconnu ou copie remise : 400 pour un type inconnu, rien d'enregistré après la remise")
    void signalementsHorsCadre() throws Exception {
        Long copieId = ((Number) JsonPath.read(demarrer(null), "$.id")).longValue();
        mockMvc.perform(post("/soumissions/" + copieId + "/signalements").header("Authorization", jeton)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"type\":\"INVENTE\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/soumissions/" + copieId + "/soumettre").header("Authorization", jeton)).andExpect(status().isOk());
        signaler(copieId, "{\"type\":\"COLLAGE_EXTERNE\",\"longueur\":500}").andExpect(jsonPath("$.signale").value(false));
        assertThat(alertes(copieId, "COLLAGE_EXTERNE")).isZero();
    }

    @Test
    @DisplayName("Plein écran exigé par l'enseignant : annoncé à l'étudiant dans sa copie")
    void pleinEcranExige() throws Exception {
        Evaluation evaluation = evaluationRepository.findById(evaluationId).orElseThrow();
        evaluation.setPleinEcranExige(true);
        evaluationRepository.save(evaluation);
        try {
            mockMvc.perform(post("/soumissions/evaluations/" + evaluationId + "/demarrer").header("Authorization", jeton))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.pleinEcranExige").value(true));
        } finally {
            Evaluation remise = evaluationRepository.findById(evaluationId).orElseThrow();
            remise.setPleinEcranExige(false);
            evaluationRepository.save(remise);
        }
    }

    // ------------------------------------------------------------------ outils

    private String demarrer(String session) throws Exception {
        return mockMvc.perform(avecSession(post("/soumissions/evaluations/" + evaluationId + "/demarrer"), session))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private MockHttpServletRequestBuilder avecSession(MockHttpServletRequestBuilder requete, String session) {
        requete.header("Authorization", jeton);
        return session == null ? requete : requete.header(SESSION, session);
    }

    private org.springframework.test.web.servlet.ResultActions signaler(Long copieId, String corps) throws Exception {
        return mockMvc.perform(post("/soumissions/" + copieId + "/signalements").header("Authorization", jeton)
                .contentType(MediaType.APPLICATION_JSON).content(corps)).andExpect(status().isOk());
    }

    private int alertes(Long copieId, String type) {
        return jdbcTemplate.queryForObject("select count(*) from alertes_anti_triche where soumission_id = ? and type = ?",
                Integer.class, copieId, type);
    }

    private String bearer(String email, String motDePasse) throws Exception {
        String reponse = mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"motDePasse\":\"" + motDePasse + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(reponse, "$.token");
    }
}
