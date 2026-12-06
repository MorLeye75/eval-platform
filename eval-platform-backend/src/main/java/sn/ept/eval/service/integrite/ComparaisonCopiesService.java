package sn.ept.eval.service.integrite;

import org.hibernate.Hibernate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.ept.eval.dto.evaluation.SimilaritesResponse;
import sn.ept.eval.dto.evaluation.SimilaritesResponse.Nature;
import sn.ept.eval.dto.evaluation.SimilaritesResponse.Niveau;
import sn.ept.eval.dto.evaluation.SimilaritesResponse.Paire;
import sn.ept.eval.model.*;
import sn.ept.eval.model.enums.StatutSoumission;
import sn.ept.eval.repository.SoumissionRepository;
import sn.ept.eval.service.EvaluationService;

import java.util.*;
import java.util.stream.Collectors;

/**
 * V2.1 — Comparaison des copies d'une évaluation, sur le serveur (rien ne sort) :
 * <ul>
 *   <li><b>code</b> et <b>réponses ouvertes</b> : ressemblance par empreintes ({@link Similarite}), question par
 *   question ; les passages présents dans plus de la moitié des copies sont ignorés ;</li>
 *   <li><b>QCM</b> : mêmes mauvaises réponses. Deux étudiants qui se trompent pareil sur plusieurs questions, dont des
 *   erreurs rares (choisies par peu de copies), c'est ce qu'une copie fait apparaître ; une bonne réponse commune ne
 *   dit rien.</li>
 * </ul>
 * Le résultat est un indice à examiner : l'enseignant ouvre les deux copies et décide. Aucune sanction automatique.
 */
@Service
public class ComparaisonCopiesService {

    /** Ressemblance de code ou de texte à partir de laquelle une paire est montrée, puis jugée forte. */
    static final double SEUIL_NOTABLE = 0.6;
    static final double SEUIL_FORTE = 0.8;
    /** QCM : mauvaises réponses identiques nécessaires, dont combien de rares, pour signaler une paire. */
    static final int QCM_FAUX_IDENTIQUES_MIN = 3;
    static final int QCM_FAUX_RARES_MIN = 2;
    static final int QCM_FAUX_RARES_FORTE = 3;
    /** Une mauvaise réponse est rare si au plus cette part des copies l'a choisie (et jamais moins de 2 copies). */
    static final double QCM_PART_RARE = 0.2;
    /** Paires renvoyées au plus, les plus fortes d'abord. */
    static final int PAIRES_MAX = 200;

    private static final Set<StatutSoumission> REMISES =
            EnumSet.of(StatutSoumission.SOUMIS, StatutSoumission.EN_CORRECTION, StatutSoumission.EVALUE);

    private final EvaluationService evaluationService;
    private final SoumissionRepository soumissionRepository;

    public ComparaisonCopiesService(EvaluationService evaluationService, SoumissionRepository soumissionRepository) {
        this.evaluationService = evaluationService;
        this.soumissionRepository = soumissionRepository;
    }

    @Transactional(readOnly = true)
    public SimilaritesResponse comparer(Long evaluationId, String email) {
        Enseignant enseignant = evaluationService.enseignantConnecte(email);
        evaluationService.evaluationDeLEnseignant(evaluationId, enseignant);
        List<Soumission> copies = copiesRemises(evaluationId);
        List<Paire> paires = paires(copies);
        return new SimilaritesResponse(evaluationId, copies.size(), paires.size() > PAIRES_MAX ? paires.subList(0, PAIRES_MAX) : paires);
    }

    /** Copies remises d'une évaluation, dans l'ordre des identifiants (paires toujours écrites dans le même sens). */
    List<Soumission> copiesRemises(Long evaluationId) {
        return soumissionRepository.findByEvaluationId(evaluationId).stream()
                .filter(s -> REMISES.contains(s.getStatut()))
                .sorted(Comparator.comparing(Soumission::getId))
                .toList();
    }

    /** Toutes les paires signalées entre ces copies, les plus fortes d'abord (utilisé aussi par l'indice d'intégrité). */
    List<Paire> paires(List<Soumission> copies) {
        Map<Long, Soumission> parId = copies.stream().collect(Collectors.toMap(Soumission::getId, s -> s, (a, b) -> a, LinkedHashMap::new));
        // Réponses par question, puis par copie
        Map<Question, Map<Long, ReponseEtudiant>> parQuestion = new LinkedHashMap<>();
        for (Soumission copie : copies) {
            for (ReponseEtudiant r : copie.getReponses()) {
                Question q = (Question) Hibernate.unproxy(r.getQuestion());
                parQuestion.computeIfAbsent(q, k -> new LinkedHashMap<>()).put(copie.getId(), r);
            }
        }
        List<Paire> paires = new ArrayList<>();
        parQuestion.entrySet().stream()
                .sorted(Comparator.comparing(e -> e.getKey().getOrdre()))
                .forEach(e -> paires.addAll(textesEtCode(e.getKey(), e.getValue(), parId)));
        paires.addAll(qcm(parQuestion, parId));
        paires.sort(Comparator.comparingDouble(Paire::score).reversed()
                .thenComparing(Paire::copieA).thenComparing(Paire::copieB));
        return paires;
    }

    // ------------------------------------------------------------------ code et texte

    private List<Paire> textesEtCode(Question question, Map<Long, ReponseEtudiant> reponses, Map<Long, Soumission> copies) {
        boolean code = question instanceof QuestionCode;
        if (!code && !(question instanceof QuestionOuverte)) return List.of();
        Map<Long, Set<Long>> empreintes = new LinkedHashMap<>();
        reponses.forEach((copieId, r) -> {
            Object reelle = Hibernate.unproxy(r);
            if (reelle instanceof ReponseCode rc) empreintes.put(copieId, Similarite.empreintesCode(rc.getCodeSoumis(), rc.getLangage()));
            if (reelle instanceof ReponseOuverte ro) empreintes.put(copieId, Similarite.empreintesTexte(ro.getTexteSoumis()));
        });
        return Similarite.comparer(empreintes, SEUIL_NOTABLE).stream().map(p -> {
            int pourcent = (int) Math.round(p.score() * 100);
            String explication = code
                    ? "Code de la question " + question.getOrdre() + " identique à " + pourcent
                    + " % (noms de variables, commentaires et mise en page ignorés)."
                    : "Réponse à la question " + question.getOrdre() + " identique à " + pourcent + " % (mêmes suites de mots).";
            return paire(copies.get(p.a()), copies.get(p.b()), code ? Nature.CODE : Nature.TEXTE, question,
                    p.score(), p.score() >= SEUIL_FORTE ? Niveau.FORTE : Niveau.NOTABLE, explication);
        }).toList();
    }

    // ------------------------------------------------------------------ QCM : mêmes mauvaises réponses

    private List<Paire> qcm(Map<Question, Map<Long, ReponseEtudiant>> parQuestion, Map<Long, Soumission> copies) {
        // Pour chaque question de QCM : mauvaise réponse de chaque copie (ensemble de choix cochés), et sa fréquence
        Map<Long, Map<Long, Set<Long>>> fauxParQuestion = new LinkedHashMap<>();
        Map<Long, Map<Set<Long>, Integer>> frequences = new HashMap<>();
        parQuestion.forEach((question, reponses) -> {
            if (!(question instanceof QuestionQCM qcm)) return;
            Set<Long> bonnes = qcm.getChoix().stream().filter(c -> Boolean.TRUE.equals(c.getEstCorrect()))
                    .map(ChoixReponse::getId).collect(Collectors.toSet());
            Map<Long, Set<Long>> faux = new HashMap<>();
            reponses.forEach((copieId, r) -> {
                if (!(Hibernate.unproxy(r) instanceof ReponseQCM rq)) return;
                Set<Long> coches = rq.getChoixCoches().stream().map(ChoixReponse::getId).collect(Collectors.toSet());
                if (!coches.isEmpty() && !coches.equals(bonnes)) faux.put(copieId, coches);
            });
            fauxParQuestion.put(question.getId(), faux);
            Map<Set<Long>, Integer> freq = new HashMap<>();
            faux.values().forEach(f -> freq.merge(f, 1, Integer::sum));
            frequences.put(question.getId(), freq);
        });
        if (fauxParQuestion.isEmpty()) return List.of();

        int seuilRare = Math.max(2, (int) Math.floor(QCM_PART_RARE * copies.size()));
        List<Long> ids = new ArrayList<>(copies.keySet());
        List<Paire> paires = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            for (int j = i + 1; j < ids.size(); j++) {
                Long a = ids.get(i), b = ids.get(j);
                int deuxFaux = 0, identiques = 0, rares = 0;
                for (Map.Entry<Long, Map<Long, Set<Long>>> e : fauxParQuestion.entrySet()) {
                    Set<Long> fa = e.getValue().get(a), fb = e.getValue().get(b);
                    if (fa == null || fb == null) continue;
                    deuxFaux++;
                    if (fa.equals(fb)) {
                        identiques++;
                        if (frequences.get(e.getKey()).get(fa) <= seuilRare) rares++;
                    }
                }
                if (identiques < QCM_FAUX_IDENTIQUES_MIN || rares < QCM_FAUX_RARES_MIN) continue;
                double score = (double) identiques / deuxFaux;
                String explication = identiques + " mauvaises réponses identiques aux QCM, dont " + rares
                        + " rares (choisies par " + seuilRare + " copies au plus), sur " + deuxFaux
                        + " questions où les deux se trompent.";
                paires.add(paire(copies.get(a), copies.get(b), Nature.QCM, null, score,
                        rares >= QCM_FAUX_RARES_FORTE ? Niveau.FORTE : Niveau.NOTABLE, explication));
            }
        }
        return paires;
    }

    // ------------------------------------------------------------------ communs

    private static Paire paire(Soumission a, Soumission b, Nature nature, Question question, double score, Niveau niveau,
                               String explication) {
        return new Paire(a.getId(), nom(a), b.getId(), nom(b), nature, question == null ? null : question.getId(),
                question == null ? null : question.getOrdre(), Math.round(score * 100) / 100.0, niveau, explication);
    }

    private static String nom(Soumission copie) {
        return copie.getEtudiant().getPrenom() + " " + copie.getEtudiant().getNom();
    }
}
