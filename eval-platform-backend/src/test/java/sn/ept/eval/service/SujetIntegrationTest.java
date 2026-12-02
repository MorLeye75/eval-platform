package sn.ept.eval.service;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import sn.ept.eval.model.Etudiant;
import sn.ept.eval.model.Evaluation;
import sn.ept.eval.model.Promotion;
import sn.ept.eval.model.enums.StatutSoumission;
import sn.ept.eval.repository.EvaluationRepository;
import sn.ept.eval.repository.PromotionRepository;
import sn.ept.eval.repository.SoumissionRepository;
import sn.ept.eval.repository.UtilisateurRepository;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * V2 — Sujet propre à chaque copie, de bout en bout sur H2 : l'enseignant crée une évaluation de 4 QCM à 2 points dont
 * 2 sont tirées, mélangées, dont une à paramètres ; chaque étudiant compose sur son sujet, la correction et la copie de
 * l'enseignant suivent ce même sujet (barème de 4 points).
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:sujets;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE")
@AutoConfigureMockMvc
class SujetIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private EvaluationRepository evaluationRepository;
    @Autowired private SoumissionRepository soumissionRepository;
    @Autowired private PromotionRepository promotionRepository;
    @Autowired private UtilisateurRepository utilisateurRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @Test
    @DisplayName("Tirage de 2 questions sur 4, mélangées, à paramètres : sujet propre à la copie, réponse hors sujet refusée, correction et barème sur les questions tirées")
    void sujetPropreALaCopie() throws Exception {
        String prof = bearer("prof@ept.sn", "prof123");
        Long evaluationId = evaluationOuverte(prof, 2);

        // Côté enseignant : options et paramètres relus tels quels
        mockMvc.perform(get("/enseignant/evaluations/" + evaluationId).header("Authorization", prof))
                .andExpect(jsonPath("$.nombreQuestionsTirees").value(2))
                .andExpect(jsonPath("$.melangerQuestions").value(true))
                .andExpect(jsonPath("$.melangerChoix").value(true))
                .andExpect(jsonPath("$.questions[0].parametres").value("a=2..9; b=2..9"));

        String etudiant = bearer(nouvelEtudiant(), "motDePasse");
        String copie = mockMvc.perform(post("/soumissions/evaluations/" + evaluationId + "/demarrer").header("Authorization", etudiant))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Integer> questionIds = JsonPath.read(copie, "$.questions[*].id");
        assertThat(questionIds).hasSize(2);
        List<String> enonces = JsonPath.read(copie, "$.questions[*].enonce");
        assertThat(enonces).noneMatch(e -> e.contains("{{"));
        List<String> textesChoix = JsonPath.read(copie, "$.questions[*].choixPossibles[*].texte");
        assertThat(textesChoix).noneMatch(t -> t.contains("{{"));
        Long copieId = ((Number) JsonPath.read(copie, "$.id")).longValue();

        // Le même sujet à la reprise
        String reprise = mockMvc.perform(post("/soumissions/evaluations/" + evaluationId + "/demarrer").header("Authorization", etudiant))
                .andReturn().getResponse().getContentAsString();
        assertThat((List<Integer>) JsonPath.read(reprise, "$.questions[*].id")).isEqualTo(questionIds);
        assertThat((List<String>) JsonPath.read(reprise, "$.questions[*].enonce")).isEqualTo(enonces);
        // Reprise sans en-tête = autre onglet : c'est désormais sa session qui est active
        String session = JsonPath.read(reprise, "$.sessionPassation");

        // Une question non tirée pour cette copie est refusée
        List<Integer> toutes = JsonPath.read(mockMvc.perform(get("/enseignant/evaluations/" + evaluationId).header("Authorization", prof))
                .andReturn().getResponse().getContentAsString(), "$.questions[*].id");
        Integer horsSujet = toutes.stream().filter(id -> !questionIds.contains(id)).findFirst().orElseThrow();
        mockMvc.perform(put("/soumissions/" + copieId + "/sauvegarder").header("Authorization", etudiant)
                        .header("X-Session-Passation", session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reponses\":[{\"questionId\":" + horsSujet + ",\"choixIds\":[]}]}"))
                .andExpect(status().isBadRequest());

        // Remise d'une copie vide : correction automatique sur les seules questions tirées (QCM), barème 4
        mockMvc.perform(post("/soumissions/" + copieId + "/soumettre").header("Authorization", etudiant)
                .header("X-Session-Passation", session)).andExpect(status().isOk());
        attendreStatut(copieId, StatutSoumission.EVALUE);
        mockMvc.perform(get("/enseignant/soumissions/" + copieId + "/copie").header("Authorization", prof))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bareme").value(4.0))
                .andExpect(jsonPath("$.reponses.length()").value(2));
    }

    @Test
    @DisplayName("Sujets différents d'un étudiant à l'autre (tirage)")
    void sujetsDifferents() throws Exception {
        String prof = bearer("prof@ept.sn", "prof123");
        Long evaluationId = evaluationOuverte(prof, 2);
        Set<List<Integer>> sujets = new HashSet<>();
        for (int i = 0; i < 8; i++) {
            String etudiant = bearer(nouvelEtudiant(), "motDePasse");
            String copie = mockMvc.perform(post("/soumissions/evaluations/" + evaluationId + "/demarrer").header("Authorization", etudiant))
                    .andReturn().getResponse().getContentAsString();
            List<Integer> ids = JsonPath.read(copie, "$.questions[*].id");
            sujets.add(ids.stream().sorted().toList());
        }
        assertThat(sujets.size()).as("8 copies, 6 sujets possibles : au moins deux différents").isGreaterThan(1);
    }

    @Test
    @DisplayName("Refus à l'enregistrement : tirage avec des points différents, tirage hors bornes, paramètres invalides ou variable non déclarée")
    void reglesDuSujet() throws Exception {
        String prof = bearer("prof@ept.sn", "prof123");
        String base = corps(2, "a=2..9; b=2..9");
        for (String faux : List.of(
                base.replaceFirst("\"points\":2", "\"points\":3"),
                base.replace("\"nombreQuestionsTirees\":2", "\"nombreQuestionsTirees\":5"),
                base.replace("\"nombreQuestionsTirees\":2", "\"nombreQuestionsTirees\":0"),
                corps(2, "a=9..2"),
                corps(2, "a=2..9"))) {
            mockMvc.perform(post("/enseignant/evaluations").header("Authorization", prof)
                            .contentType(MediaType.APPLICATION_JSON).content(faux))
                    .andExpect(status().isBadRequest());
        }
    }

    // ------------------------------------------------------------------ outils

    private Long evaluationOuverte(String prof, int tirees) throws Exception {
        String reponse = mockMvc.perform(post("/enseignant/evaluations").header("Authorization", prof)
                        .contentType(MediaType.APPLICATION_JSON).content(corps(tirees, "a=2..9; b=2..9")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        Long id = ((Number) JsonPath.read(reponse, "$.id")).longValue();
        mockMvc.perform(post("/enseignant/evaluations/" + id + "/publier").header("Authorization", prof)).andExpect(status().isOk());
        // Ouverte maintenant (créée pour demain : la date d'ouverture d'une création ne peut pas être passée)
        Evaluation evaluation = evaluationRepository.findById(id).orElseThrow();
        evaluation.setDateOuverture(LocalDateTime.now().minusMinutes(5));
        evaluation.setDateFermeture(LocalDateTime.now().plusHours(3));
        evaluationRepository.save(evaluation);
        return id;
    }

    /** 4 QCM à 2 points, la première à paramètres ; tirage de {@code tirees}, questions et choix mélangés. */
    private String corps(int tirees, String parametres) {
        LocalDateTime ouverture = LocalDateTime.now().plusDays(1).withNano(0);
        Long promotionId = promotionRepository.findByNom("DIC2 Informatique").orElseThrow().getId();
        StringBuilder questions = new StringBuilder();
        questions.append("{\"type\":\"QCM\",\"enonce\":\"Combien font {{a}} + {{b}} ?\",\"points\":2,\"estChoixMultiple\":false,")
                .append("\"parametres\":\"").append(parametres).append("\",")
                .append("\"choix\":[{\"texte\":\"{{a+b}}\",\"estCorrect\":true},{\"texte\":\"{{a*b}}\",\"estCorrect\":false},")
                .append("{\"texte\":\"{{a+b+1}}\",\"estCorrect\":false}]}");
        for (int i = 2; i <= 4; i++) {
            questions.append(",{\"type\":\"QCM\",\"enonce\":\"Question ").append(i).append("\",\"points\":2,\"estChoixMultiple\":false,")
                    .append("\"choix\":[{\"texte\":\"Oui\",\"estCorrect\":true},{\"texte\":\"Non\",\"estCorrect\":false}]}");
        }
        return "{\"titre\":\"Sujets V2\",\"description\":\"d\",\"dureeStandard\":60,"
                + "\"dateOuverture\":\"" + ouverture + "\",\"dateFermeture\":\"" + ouverture.plusDays(1) + "\","
                + "\"promotionIds\":[" + promotionId + "],\"melangerQuestions\":true,\"melangerChoix\":true,"
                + "\"nombreQuestionsTirees\":" + tirees + ",\"questions\":[" + questions + "]}";
    }

    private String nouvelEtudiant() {
        String email = "etu-sujet-" + UUID.randomUUID() + "@ept.sn";
        Promotion dic2 = promotionRepository.findByNom("DIC2 Informatique").orElseThrow();
        utilisateurRepository.save(new Etudiant("Test", "Sujet", email, passwordEncoder.encode("motDePasse"), "ETU-" + UUID.randomUUID(), dic2));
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
