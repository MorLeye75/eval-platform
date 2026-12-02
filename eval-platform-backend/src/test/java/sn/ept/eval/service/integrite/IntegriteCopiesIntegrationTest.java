package sn.ept.eval.service.integrite;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import sn.ept.eval.model.*;
import sn.ept.eval.model.enums.NiveauAlerte;
import sn.ept.eval.model.enums.StatutEvaluation;
import sn.ept.eval.model.enums.TypeAlerte;
import sn.ept.eval.model.enums.StatutSoumission;
import sn.ept.eval.repository.AlerteAntiTricheRepository;
import sn.ept.eval.repository.EvaluationRepository;
import sn.ept.eval.repository.PromotionRepository;
import sn.ept.eval.repository.SoumissionRepository;
import sn.ept.eval.repository.UtilisateurRepository;

import java.time.LocalDateTime;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * V2.1 — Comparaison des copies sur H2 : 6 copies remises dont 2 qui se recopient (code aux variables renommées, texte
 * presque identique, mêmes mauvaises réponses rares aux QCM), plus une copie en cours qui reprend le même code.
 */
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:integrite-copies;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE")
@AutoConfigureMockMvc
class IntegriteCopiesIntegrationTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private EvaluationRepository evaluationRepository;
    @Autowired private SoumissionRepository soumissionRepository;
    @Autowired private PromotionRepository promotionRepository;
    @Autowired private UtilisateurRepository utilisateurRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private AlerteAntiTricheRepository alerteRepository;

    static final String CODE_COPIE = """
            #include <stdio.h>
            int main() {
                int n, total = 0;
                scanf("%d", &n);
                for (int i = 0; i < n; i++) { int x; scanf("%d", &x); if (x % 2 == 0) { total += x; } }
                printf("%d\\n", total);
                return 0;
            }
            """;
    static final String CODE_RENOMME = """
            #include <stdio.h>
            int main(){ int taille,somme=0; scanf("%d",&taille);
              for(int k=0;k<taille;k++){ int v; scanf("%d",&v); if(v%2==0){ somme+=v; } }
              printf("%d\\n",somme); return 0; }
            """;
    static final List<String> CODES_INDEPENDANTS = List.of(
            """
            #include <stdio.h>
            int main() { int t[500]; int n; scanf("%d", &n); int lu = 0;
              while (lu < n) { scanf("%d", &t[lu]); lu = lu + 1; }
              long s = 0; int j = n - 1; while (j >= 0) { if (t[j] % 2 != 1) s = s + t[j]; j--; }
              printf("%ld\\n", s); return 0; }
            """,
            """
            #include <stdio.h>
            int pair(int v) { return v % 2 == 0; }
            int main() { int n; long acc = 0; if (scanf("%d", &n) != 1) return 1;
              do { int e; scanf("%d", &e); acc += pair(e) ? e : 0; n--; } while (n > 0);
              printf("%ld\\n", acc); return 0; }
            """,
            """
            #include <stdio.h>
            #include <stdlib.h>
            int main() { int n; scanf("%d", &n); int *v = malloc(n * sizeof(int));
              for (int a = 0; a < n; a++) scanf("%d", v + a);
              int r = 0; for (int b = n; b > 0; b--) r += (v[b - 1] & 1) ? 0 : v[b - 1];
              printf("%d\\n", r); free(v); return 0; }
            """,
            """
            #include <stdio.h>
            int main(void) { int compte; int resultat = 0; int lecture;
              scanf("%d", &compte);
              while (compte-- > 0) { scanf("%d", &lecture); switch (lecture % 2) { case 0: resultat += lecture; break; default: break; } }
              printf("%d\\n", resultat); return 0; }
            """);

    static final String TEXTE_COPIE = "Le protocole TCP établit une connexion en trois temps, numérote les segments et "
            + "retransmet ceux qui ne sont pas acquittés, ce qui garantit une livraison fiable et ordonnée des données.";
    static final String TEXTE_PROCHE = "Le protocole TCP établit une connexion en trois étapes, numérote les segments et "
            + "retransmet ceux qui ne sont pas acquittés, ce qui garantit une livraison fiable et ordonnée des données.";
    static final List<String> TEXTES_INDEPENDANTS = List.of(
            "TCP est orienté connexion : avant d'envoyer quoi que ce soit, client et serveur échangent SYN puis ACK, et chaque octet reçu est confirmé.",
            "Avec TCP, les pertes sont détectées grâce aux accusés de réception et aux délais, puis les paquets manquants sont renvoyés dans l'ordre.",
            "Le contrôle de flux et de congestion de TCP adapte le débit : la fenêtre grandit quand tout va bien et se réduit à la moindre perte.",
            "Fiabilité de TCP : sommes de contrôle, numéros de séquence, réémission après expiration du temporisateur et remise ordonnée à l'application.");

    @Test
    @DisplayName("Seule la paire qui se recopie est signalée, en code, en texte et en QCM, comme forte ; la copie en cours est ignorée")
    void paireQuiSeRecopie() throws Exception {
        Fixture f = fixture();
        String prof = bearer("prof@ept.sn", "prof123");

        String corps = mockMvc.perform(get("/enseignant/evaluations/" + f.evaluationId() + "/similarites").header("Authorization", prof))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.copiesComparees").value(6))
                .andReturn().getResponse().getContentAsString();

        List<Map<String, Object>> paires = JsonPath.read(corps, "$.paires");
        assertThat(paires).extracting(p -> p.get("nature")).containsExactlyInAnyOrder("CODE", "TEXTE", "QCM");
        Set<Integer> copies = new HashSet<>();
        paires.forEach(p -> { copies.add((Integer) p.get("copieA")); copies.add((Integer) p.get("copieB")); });
        assertThat(copies).containsExactlyInAnyOrder(f.copies().get(0).intValue(), f.copies().get(1).intValue());
        assertThat(paires).allSatisfy(p -> assertThat(p.get("niveau")).isEqualTo("FORTE"));

        Map<String, Object> code = paires.stream().filter(p -> "CODE".equals(p.get("nature"))).findFirst().orElseThrow();
        assertThat((Double) code.get("score")).isGreaterThan(0.9);
        assertThat((String) code.get("explication")).contains("question 1").contains("noms de variables");
        Map<String, Object> qcm = paires.stream().filter(p -> "QCM".equals(p.get("nature"))).findFirst().orElseThrow();
        assertThat(qcm.get("questionId")).isNull();
        assertThat((String) qcm.get("explication")).startsWith("4 mauvaises réponses identiques aux QCM, dont 4 rares");
    }

    @Test
    @DisplayName("Accès : l'enseignant propriétaire seulement (un étudiant est refusé)")
    void acces() throws Exception {
        Fixture f = fixture();
        mockMvc.perform(get("/enseignant/evaluations/" + f.evaluationId() + "/similarites")
                        .header("Authorization", bearer(f.etudiants().get(0), "motDePasse")))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Indice d'intégrité : niveaux selon les points, motifs datés et pesés, ressemblances avec la copie comparée, plus préoccupantes d'abord")
    void indiceDIntegrite() throws Exception {
        Fixture f = fixture();
        Long c1 = f.copies().get(0), c2 = f.copies().get(1), c3 = f.copies().get(2), c4 = f.copies().get(3);
        alerte(c3, TypeAlerte.CHANGEMENT_ONGLET, NiveauAlerte.MODERE, "Suspicion de triche : 3 changements d'onglets");
        for (int i = 0; i < 4; i++) alerte(c4, TypeAlerte.COLLAGE_EXTERNE, NiveauAlerte.MODERE, "Collage de 400 caractères (question 2).");
        String prof = bearer("prof@ept.sn", "prof123");

        String corps = mockMvc.perform(get("/enseignant/evaluations/" + f.evaluationId() + "/integrite").header("Authorization", prof))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.copies.length()").value(6))
                .andReturn().getResponse().getContentAsString();
        List<Map<String, Object>> copies = JsonPath.read(corps, "$.copies");
        Map<Long, Map<String, Object>> parCopie = new HashMap<>();
        copies.forEach(c -> parCopie.put(((Number) c.get("soumissionId")).longValue(), c));

        // Copies 1 et 2 : trois ressemblances fortes (code, texte, QCM), 3 points chacune
        assertThat(parCopie.get(c1)).containsEntry("niveau", "A_EXAMINER").containsEntry("points", 9);
        List<Map<String, Object>> motifs1 = JsonPath.read(corps, "$.copies[?(@.soumissionId == " + c1 + ")].motifs[*]");
        assertThat(motifs1).hasSize(3).allSatisfy(m -> {
            assertThat(m).containsEntry("categorie", "SIMILARITE").containsEntry("poids", 3);
            assertThat(((Number) m.get("autreCopie")).longValue()).isEqualTo(c2);
        });
        // Copie 4 : 4 collages, 3 comptés, le 4e listé sans poids
        assertThat(parCopie.get(c4)).containsEntry("niveau", "A_EXAMINER").containsEntry("points", 3);
        List<Integer> poids4 = JsonPath.read(corps, "$.copies[?(@.soumissionId == " + c4 + ")].motifs[*].poids");
        assertThat(poids4).containsExactly(1, 1, 1, 0);
        // Copie 3 : un changement d'onglet daté, à regarder
        assertThat(parCopie.get(c3)).containsEntry("niveau", "A_REGARDER").containsEntry("points", 1);
        List<String> dates3 = JsonPath.read(corps, "$.copies[?(@.soumissionId == " + c3 + ")].motifs[*].date");
        assertThat(dates3).hasSize(1).doesNotContainNull();
        // Les autres : rien à signaler ; ordre : les plus préoccupantes d'abord
        assertThat(copies.stream().filter(c -> "RIEN_A_SIGNALER".equals(c.get("niveau")))).hasSize(2);
        assertThat(copies).extracting(c -> (Integer) c.get("points")).isSortedAccordingTo(Comparator.reverseOrder());
    }

    @Test
    @DisplayName("Indice d'une copie : mêmes motifs ; une copie encore en cours n'a que ses alertes (pas de ressemblance)")
    void indiceDUneCopie() throws Exception {
        Fixture f = fixture();
        String prof = bearer("prof@ept.sn", "prof123");
        mockMvc.perform(get("/enseignant/soumissions/" + f.copies().get(1) + "/integrite").header("Authorization", prof))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.niveau").value("A_EXAMINER"))
                .andExpect(jsonPath("$.motifs.length()").value(3));
        // Copie en cours : même code que la copie 1, mais pas encore remise
        mockMvc.perform(get("/enseignant/soumissions/" + f.copies().get(6) + "/integrite").header("Authorization", prof))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.niveau").value("RIEN_A_SIGNALER"))
                .andExpect(jsonPath("$.motifs.length()").value(0));
        mockMvc.perform(get("/enseignant/soumissions/999999/integrite").header("Authorization", prof))
                .andExpect(status().isNotFound());
    }

    private void alerte(Long copieId, TypeAlerte type, NiveauAlerte niveau, String description) {
        transactionTemplate.executeWithoutResult(tx -> {
            AlerteAntiTriche a = new AlerteAntiTriche(description, niveau, soumissionRepository.findById(copieId).orElseThrow());
            a.setType(type);
            alerteRepository.save(a);
        });
    }

    // ------------------------------------------------------------------ outils

    record Fixture(Long evaluationId, List<Long> copies, List<String> etudiants) {}

    /** Q1 code, Q2 ouverte, Q3 à Q6 QCM (A juste, B et C faux) ; copies 1 et 2 se recopient et choisissent C partout. */
    Fixture fixture() {
        List<String> etudiants = new ArrayList<>();
        for (int i = 0; i < 7; i++) etudiants.add(nouvelEtudiant());
        return transactionTemplate.execute(tx -> {
            Enseignant prof = (Enseignant) utilisateurRepository.findByEmail("prof@ept.sn").orElseThrow();
            Evaluation e = new Evaluation();
            e.setTitre("Comparaison " + UUID.randomUUID());
            e.setDureeStandard(60);
            e.setDateOuverture(LocalDateTime.now().minusHours(3));
            e.setDateFermeture(LocalDateTime.now().minusHours(1));
            e.setStatut(StatutEvaluation.TERMINEE);
            e.setEnseignant(prof);
            e.setPromotions(new HashSet<>(Set.of(promotionRepository.findByNom("DIC2 Informatique").orElseThrow())));
            QuestionCode code = new QuestionCode("Somme des pairs", 1, 5.0);
            code.addCasDeTest(new CasDeTest("2\n1 2", "2", false));
            e.addQuestion(code);
            QuestionOuverte ouverte = new QuestionOuverte("Pourquoi TCP est-il fiable ?", 2, 4.0);
            e.addQuestion(ouverte);
            List<QuestionQCM> qcms = new ArrayList<>();
            for (int q = 3; q <= 6; q++) {
                QuestionQCM qcm = new QuestionQCM("QCM " + q, q, 1.0, false);
                qcm.addChoix(new ChoixReponse("A", true));
                qcm.addChoix(new ChoixReponse("B", false));
                qcm.addChoix(new ChoixReponse("C", false));
                e.addQuestion(qcm);
                qcms.add(qcm);
            }
            evaluationRepository.saveAndFlush(e);

            List<Long> copies = new ArrayList<>();
            for (int i = 0; i < 7; i++) {
                Soumission s = new Soumission();
                s.setEvaluation(e);
                s.setEtudiant((Etudiant) utilisateurRepository.findByEmail(etudiants.get(i)).orElseThrow());
                s.setStatut(i == 6 ? StatutSoumission.EN_COURS : StatutSoumission.EVALUE);
                ReponseCode rc = new ReponseCode();
                rc.setQuestion(code);
                rc.setLangage("c");
                rc.setCodeSoumis(i == 0 || i == 6 ? CODE_COPIE : i == 1 ? CODE_RENOMME : CODES_INDEPENDANTS.get(i - 2));
                s.addReponse(rc);
                ReponseOuverte ro = new ReponseOuverte();
                ro.setQuestion(ouverte);
                ro.setTexteSoumis(i == 0 || i == 6 ? TEXTE_COPIE : i == 1 ? TEXTE_PROCHE : TEXTES_INDEPENDANTS.get(i - 2));
                s.addReponse(ro);
                for (int q = 0; q < qcms.size(); q++) {
                    ReponseQCM rq = new ReponseQCM();
                    rq.setQuestion(qcms.get(q));
                    // copies 1, 2 et la copie en cours : C partout ; les autres : A (juste) ou B, selon la question
                    int choix = i <= 1 || i == 6 ? 2 : (i + q) % 2;
                    rq.setChoixCoches(Set.of(qcms.get(q).getChoix().get(choix)));
                    s.addReponse(rq);
                }
                copies.add(soumissionRepository.saveAndFlush(s).getId());
            }
            return new Fixture(e.getId(), copies, etudiants);
        });
    }

    private String nouvelEtudiant() {
        String email = "etu-comp-" + UUID.randomUUID() + "@ept.sn";
        Promotion dic2 = promotionRepository.findByNom("DIC2 Informatique").orElseThrow();
        utilisateurRepository.save(new Etudiant("Test", "Comparaison " + email.substring(9, 13), email,
                passwordEncoder.encode("motDePasse"), "ETU-" + UUID.randomUUID(), dic2));
        return email;
    }

    private String bearer(String email, String motDePasse) throws Exception {
        String reponse = mockMvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"motDePasse\":\"" + motDePasse + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.read(reponse, "$.token");
    }
}
