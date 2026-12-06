package sn.ept.eval.service;

import org.hibernate.Hibernate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.ept.eval.dto.correction.RevisionNoteRequest;
import sn.ept.eval.dto.reclamation.DecisionReclamationRequest;
import sn.ept.eval.dto.reclamation.ReclamationRequest;
import sn.ept.eval.dto.reclamation.ReclamationResponse;
import sn.ept.eval.exception.ReclamationImpossibleException;
import sn.ept.eval.exception.RessourceNonTrouveeException;
import sn.ept.eval.model.*;
import sn.ept.eval.model.enums.ParametreModifiable;
import sn.ept.eval.model.enums.StatutReclamation;
import sn.ept.eval.model.enums.StatutSoumission;
import sn.ept.eval.repository.ReclamationRepository;
import sn.ept.eval.repository.SoumissionRepository;
import sn.ept.eval.service.sujet.Sujet;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * V2.1 — Réclamations. L'étudiant réclame sur une question précise de sa copie, une fois les résultats publiés et dans
 * le délai fixé par l'administrateur ; une seule réclamation par question. L'enseignant, prévenu, l'accepte en revoyant
 * la note (révision tracée, note finale recalculée, l'étudiant reçoit NOTE_REVISEE) ou la rejette avec une réponse
 * (l'étudiant reçoit RECLAMATION_TRAITEE). Rien n'est automatique : la note ne change que par la décision de
 * l'enseignant.
 */
@Service
public class ReclamationService {

    static final String PREFIXE_MOTIF_ACCEPTEE = "Réclamation acceptée";

    private final ReclamationRepository reclamationRepository;
    private final SoumissionRepository soumissionRepository;
    private final SoumissionAccesService soumissionAccesService;
    private final EvaluationService evaluationService;
    private final CopieEnseignantService copieEnseignantService;
    private final NotificationService notificationService;
    private final TempsEpreuveService tempsEpreuveService;
    private final Reglages reglages;

    public ReclamationService(ReclamationRepository reclamationRepository, SoumissionRepository soumissionRepository,
                              SoumissionAccesService soumissionAccesService, EvaluationService evaluationService,
                              CopieEnseignantService copieEnseignantService, NotificationService notificationService,
                              TempsEpreuveService tempsEpreuveService, Reglages reglages) {
        this.reclamationRepository = reclamationRepository;
        this.soumissionRepository = soumissionRepository;
        this.soumissionAccesService = soumissionAccesService;
        this.evaluationService = evaluationService;
        this.copieEnseignantService = copieEnseignantService;
        this.notificationService = notificationService;
        this.tempsEpreuveService = tempsEpreuveService;
        this.reglages = reglages;
    }

    // ------------------------------------------------------------------ étudiant

    @Transactional
    public ReclamationResponse deposer(ReclamationRequest requete, String email) {
        Etudiant etudiant = soumissionAccesService.etudiantConnecte(email);
        Soumission copie = soumissionRepository.findById(requete.soumissionId())
                .orElseThrow(() -> new RessourceNonTrouveeException("Copie introuvable (ID: " + requete.soumissionId() + ")"));
        soumissionAccesService.verifierProprietaire(copie, etudiant);
        ReponseEtudiant reponse = copie.getReponses().stream()
                .filter(r -> r.getQuestion().getId().equals(requete.questionId()))
                .findFirst()
                .orElseThrow(() -> new RessourceNonTrouveeException("Aucune réponse à cette question dans votre copie."));

        Evaluation evaluation = copie.getEvaluation();
        if (!Boolean.TRUE.equals(evaluation.getResultatsPublies()) || copie.getStatut() != StatutSoumission.EVALUE) {
            throw new ReclamationImpossibleException("Les résultats de cette copie ne sont pas encore publiés.");
        }
        int delai = reglages.valeur(ParametreModifiable.RECLAMATION_DELAI_JOURS);
        LocalDateTime publication = evaluation.getResultatsPubliesLe();
        // Revue : date de publication inconnue = délai inconnu ; on refuse plutôt que de laisser réclamer sans fin
        if (publication == null || tempsEpreuveService.maintenant().isAfter(publication.plusDays(delai))) {
            throw new ReclamationImpossibleException("Le délai de réclamation (" + delai
                    + " jours après la publication des résultats) est dépassé.");
        }
        if (!Boolean.TRUE.equals(reponse.getValideeParProf()) || reponse.getNoteObtenue() == null) {
            throw new ReclamationImpossibleException("Cette réponse n'est pas encore notée.");
        }
        if (reclamationRepository.existsByReponseId(reponse.getId())) {
            throw new ReclamationImpossibleException("Vous avez déjà réclamé sur cette question : une seule réclamation par question.");
        }

        Reclamation reclamation = reclamationRepository.saveAndFlush(new Reclamation(reponse, requete.motif().trim(),
                reponse.getNoteObtenue(), tempsEpreuveService.maintenant()));
        notificationService.reclamationDeposee(reclamation);
        return versResponse(reclamation);
    }

    @Transactional(readOnly = true)
    public List<ReclamationResponse> deLaCopie(Long soumissionId, String email) {
        Etudiant etudiant = soumissionAccesService.etudiantConnecte(email);
        Soumission copie = soumissionRepository.findById(soumissionId)
                .orElseThrow(() -> new RessourceNonTrouveeException("Copie introuvable (ID: " + soumissionId + ")"));
        soumissionAccesService.verifierProprietaire(copie, etudiant);
        return reclamationRepository.deLaCopie(soumissionId).stream().map(this::versResponse).toList();
    }

    // ------------------------------------------------------------------ enseignant

    @Transactional(readOnly = true)
    public List<ReclamationResponse> deLEnseignant(String email, Long evaluationId, StatutReclamation statut) {
        Enseignant enseignant = evaluationService.enseignantConnecte(email);
        return reclamationRepository.deLEnseignant(enseignant.getId(), evaluationId, statut).stream()
                .map(this::versResponse).toList();
    }

    /** Accepter : la note est revue par le même chemin qu'une révision (trace, note finale, notification NOTE_REVISEE). */
    @Transactional
    public ReclamationResponse accepter(Long id, DecisionReclamationRequest decision, String email) {
        Enseignant enseignant = evaluationService.enseignantConnecte(email);
        Reclamation reclamation = aTraiter(id, enseignant);
        if (decision == null || decision.note() == null) {
            throw new IllegalArgumentException("La nouvelle note est obligatoire pour accepter une réclamation.");
        }
        String reponse = texte(decision.reponse());
        String motif = PREFIXE_MOTIF_ACCEPTEE + (reponse == null ? "." : " : " + reponse);
        copieEnseignantService.reviser(reclamation.getReponse().getId(), new RevisionNoteRequest(decision.note(), motif), email);

        reclamation.setStatut(StatutReclamation.ACCEPTEE);
        reclamation.setReponseEnseignant(reponse);
        reclamation.setNoteApres(reclamation.getReponse().getNoteObtenue());
        conclure(reclamation, enseignant);
        return versResponse(reclamation);
    }

    /** Rejeter : réponse obligatoire, la note ne change pas, l'étudiant est prévenu. */
    @Transactional
    public ReclamationResponse rejeter(Long id, DecisionReclamationRequest decision, String email) {
        Enseignant enseignant = evaluationService.enseignantConnecte(email);
        Reclamation reclamation = aTraiter(id, enseignant);
        String reponse = decision == null ? null : texte(decision.reponse());
        if (reponse == null) {
            throw new IllegalArgumentException("Expliquez à l'étudiant pourquoi la note est maintenue.");
        }
        reclamation.setStatut(StatutReclamation.REJETEE);
        reclamation.setReponseEnseignant(reponse);
        conclure(reclamation, enseignant);
        notificationService.reclamationRejetee(reclamation);
        return versResponse(reclamation);
    }

    private Reclamation aTraiter(Long id, Enseignant enseignant) {
        // Revue : verrouillée, puis relue ; la seconde de deux décisions simultanées voit la première et reçoit 409
        Reclamation reclamation = reclamationRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new RessourceNonTrouveeException("Réclamation introuvable (ID: " + id + ")"));
        evaluationService.verifierProprietaire(reclamation.getReponse().getSoumission().getEvaluation(), enseignant);
        if (reclamation.getStatut() != StatutReclamation.EN_ATTENTE) {
            throw new ReclamationImpossibleException("Cette réclamation a déjà été traitée.");
        }
        return reclamation;
    }

    private void conclure(Reclamation reclamation, Enseignant enseignant) {
        reclamation.setTraiteePar(enseignant);
        reclamation.setTraiteeLe(tempsEpreuveService.maintenant());
        // Écrit maintenant : deux décisions simultanées se heurtent au verrou optimiste (409), jamais en silence
        reclamationRepository.saveAndFlush(reclamation);
    }

    private static String texte(String brut) {
        return brut == null || brut.isBlank() ? null : brut.trim();
    }

    // ------------------------------------------------------------------ réponse

    private ReclamationResponse versResponse(Reclamation r) {
        ReponseEtudiant reponse = (ReponseEtudiant) Hibernate.unproxy(r.getReponse());
        Soumission copie = reponse.getSoumission();
        Evaluation evaluation = copie.getEvaluation();
        Question question = (Question) Hibernate.unproxy(reponse.getQuestion());
        return new ReclamationResponse(r.getId(), copie.getId(), evaluation.getId(), evaluation.getTitre(),
                copie.getEtudiant().getPrenom() + " " + copie.getEtudiant().getNom(), question.getId(), question.getOrdre(),
                Sujet.enonce(copie, question), contenu(copie, question, reponse), question.getPoints(), r.getMotif(),
                r.getStatut(), r.getDeposeeLe(), r.getNoteAvant(), r.getNoteApres(), reponse.getNoteObtenue(),
                r.getReponseEnseignant(), r.getTraiteeLe());
    }

    /** Ce que l'étudiant a répondu : texte, code, ou choix cochés tels qu'il les a lus. */
    private static String contenu(Soumission copie, Question question, ReponseEtudiant reponse) {
        if (reponse instanceof ReponseOuverte o) return o.getTexteSoumis();
        if (reponse instanceof ReponseCode c) return c.getCodeSoumis();
        if (reponse instanceof ReponseQCM q) {
            return q.getChoixCoches().stream().sorted(Comparator.comparing(ChoixReponse::getId))
                    .map(ch -> Sujet.texteChoix(copie, question, ch)).collect(Collectors.joining(" ; "));
        }
        return null;
    }
}
