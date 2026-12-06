package sn.ept.eval.service;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import sn.ept.eval.model.Etudiant;
import sn.ept.eval.model.Evaluation;
import sn.ept.eval.model.Promotion;
import sn.ept.eval.model.enums.StatutSoumission;
import sn.ept.eval.repository.EvaluationRepository;
import sn.ept.eval.repository.PromotionRepository;
import sn.ept.eval.repository.SoumissionRepository;
import sn.ept.eval.repository.UtilisateurRepository;
import sn.ept.eval.service.ia.CorrecteurIA;
import sn.ept.eval.service.ia.CorrecteurIA.Proposition;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * V2.1 — Grille de correction d'une question ouverte : enregistrée et relue par l'enseignant, jamais montrée à
 * l'étudiant, transmise au modèle avec les valeurs de la copie (questions à paramètres).
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:grille-correction;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE")
@AutoConfigureMockMvc
class GrilleCorrectionIntegrationTest {

    private static final String GRILLE = "Résultat attendu : {{n*n}}. 1 point pour la méthode, 1 point pour le résultat.";

    @Autowired private MockMvc mockMvc;
    @Autowired private CorrectionIAService correctionIAService;
    @Autowired private EvaluationRepository evaluationRepository;
    @Autowired private SoumissionRepository soumissionRepository;
    @Autowired private PromotionRepository promotionRepository;
    @Autowired private UtilisateurRepository utilisateurRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoBean private CorrecteurIA correcteur;

    @BeforeEach
    void modele() {
        reset(correcteur);
        when(correcteur.proposer(anyString(), nullable(String.class), anyDouble(), anyString()))
                .thenReturn(new Proposition(2.0, "Méthode et résultat justes."));
    }

    @Test
    @DisplayName("Grille relue par l'enseignant, absente du sujet de l'étudiant, transmise au modèle avec les valeurs de la copie")
    void grilleTransmiseAuModeleSeulement() throws Exception {
        String prof = bearer("prof@ept.sn", "prof123");
        Long evaluationId = evaluationOuverte(prof, corps(GRILLE, "OUVERTE"));

        mockMvc.perform(get("/enseignant/evaluations/" + evaluationId).header("Authorization", prof))
                .andExpect(jsonPath("$.questions[0].grilleCorrection").value(GRILLE));

        String etudiant = bearer(nouvelEtudiant(), "motDePasse");
        String copie = mockMvc.perform(post("/soumissions/evaluations/" + evaluationId + "/demarrer").header("Authorization", etudiant))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(copie).doesNotContain("grille").doesNotContain("Résultat attendu");
        Long copieId = ((Number) JsonPath.read(copie, "$.id")).longValue();
        String session = JsonPath.read(copie, "$.sessionPassation");
        Integer questionId = JsonPath.read(copie, "$.questions[0].id");
        String enonce = JsonPath.read(copie, "$.questions[0].enonce");
        Matcher m = Pattern.compile("Calculez (\\d+) au carré").matcher(enonce);
        assertThat(m.find()).as(enonce).isTrue();
        long n = Long.parseLong(m.group(1));

        mockMvc.perform(put("/soumissions/" + copieId + "/sauvegarder").header("Authorization", etudiant)
                        .header("X-Session-Passation", session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reponses\":[{\"questionId\":" + questionId + ",\"texteSoumis\":\"" + n + " fois " + n + "\"}]}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/soumissions/" + copieId + "/soumettre").header("Authorization", etudiant)
                .header("X-Session-Passation", session)).andExpect(status().isOk());
        attendreStatut(copieId, StatutSoumission.EN_CORRECTION);

        Long reponseId = jdbcTemplate.queryForObject("select id from reponses_etudiant where soumission_id = ?", Long.class, copieId);
        correctionIAService.proposer(reponseId);

        ArgumentCaptor<String> grille = ArgumentCaptor.forClass(String.class);
        verify(correcteur).proposer(eq("Calculez " + n + " au carré."), grille.capture(), eq(2.0), eq(n + " fois " + n));
        assertThat(grille.getValue()).isEqualTo("Résultat attendu : " + (n * n) + ". 1 point pour la méthode, 1 point pour le résultat.");
    }

    @Test
    @DisplayName("Refus : grille sur une question qui n'est pas ouverte, grille avec une variable non déclarée, grille trop longue")
    void reglesDeLaGrille() throws Exception {
        String prof = bearer("prof@ept.sn", "prof123");
        for (String faux : List.of(
                corps("Le bon choix est Oui", "QCM"),
                corps("Résultat : {{m}}", "OUVERTE"),
                corps("x".repeat(5001), "OUVERTE"))) {
            mockMvc.perform(post("/enseignant/evaluations").header("Authorization", prof)
                            .contentType(MediaType.APPLICATION_JSON).content(faux))
                    .andExpect(status().isBadRequest());
        }
        // Sans grille : accepté, et relu comme absent
        String reponse = mockMvc.perform(post("/enseignant/evaluations").header("Authorization", prof)
                        .contentType(MediaType.APPLICATION_JSON).content(corps("   ", "OUVERTE")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat((Object) JsonPath.read(reponse, "$.questions[0].grilleCorrection")).isNull();
    }

    // ------------------------------------------------------------------ outils

    private Long evaluationOuverte(String prof, String corps) throws Exception {
        String reponse = mockMvc.perform(post("/enseignant/evaluations").header("Authorization", prof)
                        .contentType(MediaType.APPLICATION_JSON).content(corps))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Long id = ((Number) JsonPath.read(reponse, "$.id")).longValue();
        mockMvc.perform(post("/enseignant/evaluations/" + id + "/publier").header("Authorization", prof)).andExpect(status().isOk());
        Evaluation evaluation = evaluationRepository.findById(id).orElseThrow();
        evaluation.setDateOuverture(LocalDateTime.now().minusMinutes(5));
        evaluation.setDateFermeture(LocalDateTime.now().plusHours(3));
        evaluationRepository.save(evaluation);
        return id;
    }

    /** Une question de 2 points à paramètres, de type {@code type}, avec la grille donnée. */
    private String corps(String grille, String type) {
        LocalDateTime ouverture = LocalDateTime.now().plusDays(1).withNano(0);
        Long promotionId = promotionRepository.findByNom("DIC2 Informatique").orElseThrow().getId();
        String question = "{\"type\":\"" + type + "\",\"enonce\":\"Calculez {{n}} au carré.\",\"points\":2,"
                + "\"parametres\":\"n=11..99\",\"grilleCorrection\":\"" + grille + "\""
                + ("QCM".equals(type) ? ",\"estChoixMultiple\":false,\"choix\":[{\"texte\":\"Oui\",\"estCorrect\":true},"
                + "{\"texte\":\"Non\",\"estCorrect\":false}]" : "") + "}";
        return "{\"titre\":\"Grille V2.1\",\"description\":\"d\",\"dureeStandard\":60,"
                + "\"dateOuverture\":\"" + ouverture + "\",\"dateFermeture\":\"" + ouverture.plusDays(1) + "\","
                + "\"promotionIds\":[" + promotionId + "],\"questions\":[" + question + "]}";
    }

    private String nouvelEtudiant() {
        String email = "etu-grille-" + UUID.randomUUID() + "@ept.sn";
        Promotion dic2 = promotionRepository.findByNom("DIC2 Informatique").orElseThrow();
        utilisateurRepository.save(new Etudiant("Test", "Grille", email, passwordEncoder.encode("motDePasse"), "ETU-" + UUID.randomUUID(), dic2));
        return email;
    }

    private void attendreStatut(Long copieId, StatutSoumission attendu) throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            if (soumissionRepository.findById(copieId).orElseThrow().getStatut() == attendu) return;
            Thread.sleep(100);
        }
        assertThat(soumissionRepository.findById(copieId).orElseThrow().getStatut()).isEqualTo(attendu);
    }

    private String bearer(String email, String motDePasse) throws Exception {
        String reponse = mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"motDePasse\":\"" + motDePasse + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(reponse, "$.token");
    }
}
