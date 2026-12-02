package sn.ept.eval.service.integrite;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.ept.eval.dto.evaluation.IntegriteResponse;
import sn.ept.eval.dto.evaluation.IntegriteResponse.IndiceCopie;
import sn.ept.eval.dto.evaluation.IntegriteResponse.Motif;
import sn.ept.eval.dto.evaluation.IntegriteResponse.Niveau;
import sn.ept.eval.dto.evaluation.SimilaritesResponse.Paire;
import sn.ept.eval.exception.RessourceNonTrouveeException;
import sn.ept.eval.model.AlerteAntiTriche;
import sn.ept.eval.model.Enseignant;
import sn.ept.eval.model.Soumission;
import sn.ept.eval.model.enums.NiveauAlerte;
import sn.ept.eval.model.enums.TypeAlerte;
import sn.ept.eval.repository.AlerteAntiTricheRepository;
import sn.ept.eval.repository.SoumissionRepository;
import sn.ept.eval.service.EvaluationService;

import java.util.*;

/**
 * V2.1 — Indice d'intégrité expliqué. Chaque motif (alerte de l'épreuve ou ressemblance avec une autre copie) a un
 * poids fixe et connu ; la somme donne un niveau : 0 rien à signaler, 1 ou 2 à regarder, 3 et plus à examiner.
 *
 * <p>Les poids restent bas pour ce qui a souvent une explication honnête (un onglet changé, un second écran branché,
 * la copie rouverte sur un autre appareil, une remise tardive après une coupure) ; une ressemblance forte avec une
 * autre copie suffit, seule, à demander un examen. Le niveau oriente la lecture de l'enseignant ; il ne sanctionne
 * jamais et ne change aucune note.
 */
@Service
public class IndiceIntegriteService {

    static final int POIDS_ALERTE = 1;
    /** Changement d'onglet : l'alerte du seuil élevé compte double (sorties répétées). */
    static final int POIDS_ONGLET_ELEVE = 2;
    /** Collages venus de l'extérieur : chacun compte, jusqu'à ce plafond (les suivants sont listés, sans poids). */
    static final int COLLAGES_COMPTES_MAX = 3;
    static final int POIDS_SIMILARITE_FORTE = 3;
    static final int POIDS_SIMILARITE_NOTABLE = 1;
    static final int SEUIL_A_REGARDER = 1;
    static final int SEUIL_A_EXAMINER = 3;

    private final EvaluationService evaluationService;
    private final ComparaisonCopiesService comparaisonService;
    private final AlerteAntiTricheRepository alerteRepository;
    private final SoumissionRepository soumissionRepository;

    public IndiceIntegriteService(EvaluationService evaluationService, ComparaisonCopiesService comparaisonService,
                                  AlerteAntiTricheRepository alerteRepository, SoumissionRepository soumissionRepository) {
        this.evaluationService = evaluationService;
        this.comparaisonService = comparaisonService;
        this.alerteRepository = alerteRepository;
        this.soumissionRepository = soumissionRepository;
    }

    /** Indice de chaque copie remise, les plus préoccupantes d'abord. */
    @Transactional(readOnly = true)
    public IntegriteResponse evaluation(Long evaluationId, String email) {
        Enseignant enseignant = evaluationService.enseignantConnecte(email);
        evaluationService.evaluationDeLEnseignant(evaluationId, enseignant);
        List<Soumission> copies = comparaisonService.copiesRemises(evaluationId);
        List<Paire> paires = comparaisonService.paires(copies);
        Map<Long, List<AlerteAntiTriche>> alertes = new HashMap<>();
        alerteRepository.findBySoumissionEvaluationId(evaluationId)
                .forEach(a -> alertes.computeIfAbsent(a.getSoumission().getId(), k -> new ArrayList<>()).add(a));
        List<IndiceCopie> indices = new ArrayList<>(copies.stream()
                .map(c -> indice(c, alertes.getOrDefault(c.getId(), List.of()), paires))
                .toList());
        indices.sort(Comparator.comparingInt(IndiceCopie::points).reversed().thenComparing(IndiceCopie::etudiant));
        return new IntegriteResponse(evaluationId, indices);
    }

    /** Indice d'une copie (vue de la copie par l'enseignant). Une copie encore en cours n'a que ses alertes. */
    @Transactional(readOnly = true)
    public IndiceCopie copie(Long soumissionId, String email) {
        Enseignant enseignant = evaluationService.enseignantConnecte(email);
        Soumission copie = soumissionRepository.findById(soumissionId)
                .orElseThrow(() -> new RessourceNonTrouveeException("Copie introuvable (ID: " + soumissionId + ")"));
        evaluationService.evaluationDeLEnseignant(copie.getEvaluation().getId(), enseignant);
        List<Soumission> copies = comparaisonService.copiesRemises(copie.getEvaluation().getId());
        List<Paire> paires = copies.stream().anyMatch(c -> c.getId().equals(soumissionId))
                ? comparaisonService.paires(copies) : List.of();
        return indice(copie, alerteRepository.findBySoumissionId(soumissionId), paires);
    }

    // ------------------------------------------------------------------ calcul

    IndiceCopie indice(Soumission copie, List<AlerteAntiTriche> alertes, List<Paire> paires) {
        List<Motif> motifs = new ArrayList<>();
        int collages = 0;
        for (AlerteAntiTriche a : alertes.stream().sorted(Comparator.comparing(AlerteAntiTriche::getDateDetection)).toList()) {
            int poids = POIDS_ALERTE;
            if (a.getType() == TypeAlerte.CHANGEMENT_ONGLET && a.getNiveau() == NiveauAlerte.ELEVE) poids = POIDS_ONGLET_ELEVE;
            if (a.getType() == TypeAlerte.COLLAGE_EXTERNE && ++collages > COLLAGES_COMPTES_MAX) poids = 0;
            motifs.add(new Motif(a.getDateDetection(), a.getType().name(), a.getDescription(), poids, null));
        }
        for (Paire p : paires) {
            boolean estA = p.copieA().equals(copie.getId());
            if (!estA && !p.copieB().equals(copie.getId())) continue;
            String autre = estA ? p.etudiantB() : p.etudiantA();
            int poids = p.niveau() == sn.ept.eval.dto.evaluation.SimilaritesResponse.Niveau.FORTE
                    ? POIDS_SIMILARITE_FORTE : POIDS_SIMILARITE_NOTABLE;
            motifs.add(new Motif(null, "SIMILARITE", p.explication() + " Copie comparée : " + autre + ".", poids,
                    estA ? p.copieB() : p.copieA()));
        }
        int points = motifs.stream().mapToInt(Motif::poids).sum();
        Niveau niveau = points >= SEUIL_A_EXAMINER ? Niveau.A_EXAMINER
                : points >= SEUIL_A_REGARDER ? Niveau.A_REGARDER : Niveau.RIEN_A_SIGNALER;
        String etudiant = copie.getEtudiant().getPrenom() + " " + copie.getEtudiant().getNom();
        return new IndiceCopie(copie.getId(), etudiant, niveau, points, motifs);
    }
}
