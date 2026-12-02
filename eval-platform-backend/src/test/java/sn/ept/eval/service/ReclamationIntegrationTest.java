package sn.ept.eval.service;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import sn.ept.eval.dto.reclamation.DecisionReclamationRequest;
import sn.ept.eval.model.*;
import sn.ept.eval.model.enums.StatutEvaluation;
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
 * V2.1 — Réclamation sur une question précise, de bout en bout sur H2 : dépôt par l'étudiant après la publication,
 * enseignant prévenu, acceptation (révision tracée, note finale recalculée, NOTE_REVISEE) ou rejet motivé
 * (RECLAMATION_TRAITEE), et les refus : résultats non publiés, délai dépassé, copie d'un autre, doublon.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:reclamations;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE")
@AutoConfigureMockMvc
class ReclamationIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private EvaluationRepository evaluationRepository;
    @Autowired private SoumissionRepository soumissionRepository;
    @Autowired private PromotionRepository promotionRepository;
    @Autowired private UtilisateurRepository utilisateurRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private ReclamationService reclamationService;

    record Cas(Long evaluationId, Long copieId, Long question1, Long question2, String etudiant) {}

    @Test
    @DisplayName("Parcours accepté : dépôt, enseignant prévenu, liste, acceptation avec une nouvelle note -> révision tracée, note finale recalculée, NOTE_REVISEE seule")
    void reclamationAcceptee() throws Exception {
        Cas cas = copiePubliee();
        String etudiant = bearer(cas.etudiant(), "motDePasse");
        String prof = bearer("prof@ept.sn", "prof123");
        long notifsProfAvant = notifications("prof@ept.sn", "RECLAMATION_DEPOSEE");

        String depot = mockMvc.perform(post("/etudiant/reclamations").header("Authorization", etudiant)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corps(cas.copieId(), cas.question1(), "J'ai cité les trois étapes de la connexion, voir la deuxième phrase.")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.statut").value("EN_ATTENTE"))
                .andExpect(jsonPath("$.noteAvant").value(1.0))
                .andExpect(jsonPath("$.numeroQuestion").value(1))
                .andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(depot, "$.id");
        assertThat(notifications("prof@ept.sn", "RECLAMATION_DEPOSEE")).isEqualTo(notifsProfAvant + 1);

        // Une seule réclamation par question
        mockMvc.perform(post("/etudiant/reclamations").header("Authorization", etudiant).contentType(MediaType.APPLICATION_JSON)
                        .content(corps(cas.copieId(), cas.question1(), "Je réclame une seconde fois pour la même question.")))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/etudiant/reclamations?soumissionId=" + cas.copieId()).header("Authorization", etudiant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        mockMvc.perform(get("/enseignant/reclamations?statut=EN_ATTENTE&evaluationId=" + cas.evaluationId()).header("Authorization", prof))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].etudiant").value("Test Réclamante"))
                .andExpect(jsonPath("$[0].question").value("Décrivez l'ouverture d'une connexion TCP."))
                .andExpect(jsonPath("$[0].reponse").value("SYN, SYN-ACK puis ACK."))
                .andExpect(jsonPath("$[0].pointsMax").value(4.0))
                .andExpect(jsonPath("$[0].motif").value("J'ai cité les trois étapes de la connexion, voir la deuxième phrase."));

        // Même note : refusé ; nouvelle note : acceptée
        mockMvc.perform(put("/enseignant/reclamations/" + id + "/accepter").header("Authorization", prof)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":1,\"reponse\":\"ok\"}"))
                .andExpect(status().isBadRequest());
        long revueAvant = notifications(cas.etudiant(), "NOTE_REVISEE");
        mockMvc.perform(put("/enseignant/reclamations/" + id + "/accepter").header("Authorization", prof)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"note\":3.5,\"reponse\":\"Vous avez raison, les trois étapes y sont.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("ACCEPTEE"))
                .andExpect(jsonPath("$.noteApres").value(3.5));

        assertThat(jdbcTemplate.queryForObject("select note_finale from soumissions where id = ?", Double.class, cas.copieId())).isEqualTo(5.5);
        assertThat(jdbcTemplate.queryForObject("select motif from revisions_note r join reponses_etudiant e on e.id = r.reponse_id"
                + " where e.soumission_id = ?", String.class, cas.copieId())).startsWith("Réclamation acceptée").contains("trois étapes");
        assertThat(notifications(cas.etudiant(), "NOTE_REVISEE")).isEqualTo(revueAvant + 1);
        assertThat(notifications(cas.etudiant(), "RECLAMATION_TRAITEE")).isZero();
        // Déjà traitée
        mockMvc.perform(put("/enseignant/reclamations/" + id + "/rejeter").header("Authorization", prof)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reponse\":\"Trop tard\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Rejet : réponse obligatoire, note inchangée, étudiant prévenu (RECLAMATION_TRAITEE) et réponse lisible par lui")
    void reclamationRejetee() throws Exception {
        Cas cas = copiePubliee();
        String etudiant = bearer(cas.etudiant(), "motDePasse");
        String prof = bearer("prof@ept.sn", "prof123");
        int id = JsonPath.read(mockMvc.perform(post("/etudiant/reclamations").header("Authorization", etudiant)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corps(cas.copieId(), cas.question2(), "La réponse B me semble aussi correcte d'après le cours.")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");

        mockMvc.perform(put("/enseignant/reclamations/" + id + "/rejeter").header("Authorization", prof)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reponse\":\"  \"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/enseignant/reclamations/" + id + "/rejeter").header("Authorization", prof)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reponse\":\"B confond UDP et TCP : la note est maintenue.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("REJETEE"));

        assertThat(jdbcTemplate.queryForObject("select note_finale from soumissions where id = ?", Double.class, cas.copieId())).isEqualTo(3.0);
        assertThat(notifications(cas.etudiant(), "RECLAMATION_TRAITEE")).isEqualTo(1);
        mockMvc.perform(get("/etudiant/reclamations?soumissionId=" + cas.copieId()).header("Authorization", etudiant))
                .andExpect(jsonPath("$[0].statut").value("REJETEE"))
                .andExpect(jsonPath("$[0].reponseEnseignant").value("B confond UDP et TCP : la note est maintenue."));
    }

    @Test
    @DisplayName("Refus de dépôt : motif trop court, résultats non publiés, délai dépassé, copie d'un autre étudiant, question hors de la copie")
    void refus() throws Exception {
        Cas cas = copiePubliee();
        String etudiant = bearer(cas.etudiant(), "motDePasse");
        String motif = "Ma réponse correspond au corrigé du cours.";

        mockMvc.perform(post("/etudiant/reclamations").header("Authorization", etudiant).contentType(MediaType.APPLICATION_JSON)
                        .content(corps(cas.copieId(), cas.question1(), "Revoir")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/etudiant/reclamations").header("Authorization", bearer(nouvelEtudiant(), "motDePasse"))
                        .contentType(MediaType.APPLICATION_JSON).content(corps(cas.copieId(), cas.question1(), motif)))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/etudiant/reclamations").header("Authorization", etudiant).contentType(MediaType.APPLICATION_JSON)
                        .content(corps(cas.copieId(), 999_999L, motif)))
                .andExpect(status().isNotFound());

        jdbcTemplate.update("update evaluations set resultats_publies_le = ? where id = ?", LocalDateTime.now().minusDays(8), cas.evaluationId());
        mockMvc.perform(post("/etudiant/reclamations").header("Authorization", etudiant).contentType(MediaType.APPLICATION_JSON)
                        .content(corps(cas.copieId(), cas.question1(), motif)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("7 jours")));

        jdbcTemplate.update("update evaluations set resultats_publies = false, resultats_publies_le = null where id = ?", cas.evaluationId());
        mockMvc.perform(post("/etudiant/reclamations").header("Authorization", etudiant).contentType(MediaType.APPLICATION_JSON)
                        .content(corps(cas.copieId(), cas.question1(), motif)))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Revue : deux « Accepter » simultanés sur la même réclamation : un seul passe, l'autre reçoit « déjà traitée » (jamais une erreur trompeuse)")
    void decisionsSimultanees() throws Exception {
        Cas cas = copiePubliee();
        String etudiant = bearer(cas.etudiant(), "motDePasse");
        int id = JsonPath.read(mockMvc.perform(post("/etudiant/reclamations").header("Authorization", etudiant)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corps(cas.copieId(), cas.question1(), "Les trois étapes de la connexion y sont.")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");

        java.util.concurrent.ExecutorService fils = java.util.concurrent.Executors.newFixedThreadPool(2);
        java.util.concurrent.CountDownLatch depart = new java.util.concurrent.CountDownLatch(1);
        List<java.util.concurrent.Future<String>> resultats = new java.util.ArrayList<>();
        for (int i = 0; i < 2; i++) {
            resultats.add(fils.submit(() -> {
                depart.await();
                try {
                    reclamationService.accepter((long) id, new DecisionReclamationRequest(3.5, "D'accord."), "prof@ept.sn");
                    return "OK";
                } catch (RuntimeException e) {
                    return e.getClass().getSimpleName();
                }
            }));
        }
        depart.countDown();
        List<String> issues = new java.util.ArrayList<>();
        for (var r : resultats) issues.add(r.get(30, java.util.concurrent.TimeUnit.SECONDS));
        fils.shutdown();
        assertThat(issues).containsExactlyInAnyOrder("OK", "ReclamationImpossibleException");
        assertThat(jdbcTemplate.queryForObject("select count(*) from revisions_note r join reponses_etudiant e on e.id = r.reponse_id"
                + " where e.soumission_id = ?", Integer.class, cas.copieId())).isEqualTo(1);
    }

    @Test
    @DisplayName("Revue : résultats publiés sans date de publication connue : réclamation refusée (jamais un délai sans fin)")
    void sansDateDePublication() throws Exception {
        Cas cas = copiePubliee();
        jdbcTemplate.update("update evaluations set resultats_publies_le = null where id = ?", cas.evaluationId());
        mockMvc.perform(post("/etudiant/reclamations").header("Authorization", bearer(cas.etudiant(), "motDePasse"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(corps(cas.copieId(), cas.question1(), "Ma réponse correspond au cours.")))
                .andExpect(status().isConflict());
    }

    // ------------------------------------------------------------------ outils

    private static String corps(Long soumissionId, Long questionId, String motif) {
        return "{\"soumissionId\":" + soumissionId + ",\"questionId\":" + questionId + ",\"motif\":\"" + motif + "\"}";
    }

    private long notifications(String email, String type) {
        return jdbcTemplate.queryForObject("select count(*) from notifications n join utilisateurs u on u.id = n.utilisateur_id"
                + " where u.email = ? and n.type = ?", Long.class, email, type);
    }

    /** Copie EVALUE, résultats publiés : Q1 ouverte notée 1 / 4, Q2 QCM notée 2 / 2 ; note finale 3. */
    private Cas copiePubliee() {
        String email = nouvelEtudiant();
        return transactionTemplate.execute(tx -> {
            Enseignant prof = (Enseignant) utilisateurRepository.findByEmail("prof@ept.sn").orElseThrow();
            Evaluation e = new Evaluation();
            e.setTitre("Réclamations " + UUID.randomUUID());
            e.setDureeStandard(60);
            e.setDateOuverture(LocalDateTime.now().minusDays(2));
            e.setDateFermeture(LocalDateTime.now().minusDays(1));
            e.setStatut(StatutEvaluation.TERMINEE);
            e.setResultatsPublies(true);
            e.setResultatsPubliesLe(LocalDateTime.now().minusHours(2));
            e.setEnseignant(prof);
            e.setPromotions(new HashSet<>(Set.of(promotionRepository.findByNom("DIC2 Informatique").orElseThrow())));
            QuestionOuverte q1 = new QuestionOuverte("Décrivez l'ouverture d'une connexion TCP.", 1, 4.0);
            e.addQuestion(q1);
            QuestionQCM q2 = new QuestionQCM("Quel protocole est fiable ?", 2, 2.0, false);
            q2.addChoix(new ChoixReponse("TCP", true));
            q2.addChoix(new ChoixReponse("UDP", false));
            e.addQuestion(q2);
            evaluationRepository.saveAndFlush(e);

            Soumission s = new Soumission();
            s.setEvaluation(e);
            s.setEtudiant((Etudiant) utilisateurRepository.findByEmail(email).orElseThrow());
            s.setStatut(StatutSoumission.EVALUE);
            s.setDateRemise(LocalDateTime.now().minusDays(1));
            ReponseOuverte r1 = new ReponseOuverte();
            r1.setQuestion(q1);
            r1.setTexteSoumis("SYN, SYN-ACK puis ACK.");
            r1.setNoteObtenue(1.0);
            r1.setValideeParProf(true);
            s.addReponse(r1);
            ReponseQCM r2 = new ReponseQCM();
            r2.setQuestion(q2);
            r2.setChoixCoches(Set.of(q2.getChoix().get(0)));
            r2.setNoteObtenue(2.0);
            r2.setValideeParProf(true);
            s.addReponse(r2);
            s.setNoteFinale(3.0);
            Long copieId = soumissionRepository.saveAndFlush(s).getId();
            return new Cas(e.getId(), copieId, q1.getId(), q2.getId(), email);
        });
    }

    private String nouvelEtudiant() {
        String email = "etu-recl-" + UUID.randomUUID() + "@ept.sn";
        Promotion dic2 = promotionRepository.findByNom("DIC2 Informatique").orElseThrow();
        utilisateurRepository.save(new Etudiant("Réclamante", "Test", email, passwordEncoder.encode("motDePasse"),
                "ETU-" + UUID.randomUUID(), dic2));
        return email;
    }

    private String bearer(String email, String motDePasse) throws Exception {
        String reponse = mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"motDePasse\":\"" + motDePasse + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(reponse, "$.token");
    }
}
