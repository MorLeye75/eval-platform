package sn.ept.eval.service;

import java.util.UUID;
import sn.ept.eval.exception.SessionRemplaceeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.ept.eval.dto.soumission.*;
import sn.ept.eval.exception.AccesRefuseException;
import sn.ept.eval.exception.RessourceNonTrouveeException;
import sn.ept.eval.exception.SoumissionNonModifiableException;
import sn.ept.eval.exception.TempsEcouleException;
import sn.ept.eval.exception.VersionObsoleteException;
import sn.ept.eval.model.*;
import sn.ept.eval.model.enums.StatutEvaluation;
import sn.ept.eval.model.enums.StatutSoumission;
import sn.ept.eval.repository.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
@Transactional
public class SoumissionService {

    private static final Logger log = LoggerFactory.getLogger(SoumissionService.class);
    private static final java.security.SecureRandom GRAINES = new java.security.SecureRandom();

    private final SoumissionRepository soumissionRepository;
    private final EvaluationRepository evaluationRepository;
    private final EtudiantRepository etudiantRepository;
    private final EnregistrementReponsesService enregistrementReponsesService;
    private final CorrectionDeclencheur correctionDeclencheur;
    private final TempsEpreuveService tempsEpreuveService;
    private final SoumissionMapper soumissionMapper;
    private final SoumissionAccesService soumissionAccesService;
    private final AntiTricheService antiTricheService;
    private final ClotureCopiesService clotureCopiesService;
    private final QuizService quizService;

    public SoumissionService(SoumissionRepository soumissionRepository,
                             EvaluationRepository evaluationRepository,
                             EtudiantRepository etudiantRepository,
                             EnregistrementReponsesService enregistrementReponsesService,
                             CorrectionDeclencheur correctionDeclencheur,
                             TempsEpreuveService tempsEpreuveService,
                             SoumissionMapper soumissionMapper,
                             SoumissionAccesService soumissionAccesService,
                             AntiTricheService antiTricheService,
                             ClotureCopiesService clotureCopiesService,
                             QuizService quizService) {
        this.quizService = quizService;
        this.soumissionRepository = soumissionRepository;
        this.evaluationRepository = evaluationRepository;
        this.etudiantRepository = etudiantRepository;
        this.enregistrementReponsesService = enregistrementReponsesService;
        this.correctionDeclencheur = correctionDeclencheur;
        this.tempsEpreuveService = tempsEpreuveService;
        this.soumissionMapper = soumissionMapper;
        this.soumissionAccesService = soumissionAccesService;
        this.antiTricheService = antiTricheService;
        this.clotureCopiesService = clotureCopiesService;
    }

    /**
     * Démarrer ou reprendre une session d'évaluation pour l'étudiant connecté (Diagramme de Séquence DS-10).
     * Une copie existante est toujours renvoyée selon son état (en cours, expirée puis clôturée, remise),
     * même après la fermeture de l'évaluation ; les conditions d'ouverture ne s'appliquent qu'à la création.
     */
    public SoumissionDetailResponse demarrerOuReprendre(Long evaluationId, String userEmail) {
        return demarrerOuReprendre(evaluationId, userEmail, null, false);
    }

    /**
     * V2 : démarrage ou reprise depuis un onglet. {@code session} est l'identifiant que cet onglet a reçu (en-tête
     * X-Session-Passation, null au premier chargement). Même identifiant : rechargement de la page, rien ne change.
     * Sinon la copie est reprise ici : nouvel identifiant, l'ancienne session est coupée (409 SESSION_REMPLACEE à sa
     * prochaine action) et, si elle existait, une alerte SESSION_MULTIPLE est levée.
     */
    public SoumissionDetailResponse demarrerOuReprendre(Long evaluationId, String userEmail, String session) {
        return demarrerOuReprendre(evaluationId, userEmail, session, true);
    }

    private SoumissionDetailResponse demarrerOuReprendre(Long evaluationId, String userEmail, String session, boolean gererSession) {
        Etudiant etudiant = soumissionAccesService.etudiantConnecte(userEmail);
        // Verrou partagé avant tout contrôle : une dépublication en cours (DS-04, FOR UPDATE) est attendue, et son
        // statut BROUILLON est vu ; sans lui, la copie serait créée sur l'évaluation repassée en brouillon
        Evaluation evaluation = evaluationRepository.findByIdForShare(evaluationId)
                .orElseThrow(() -> new RessourceNonTrouveeException("Évaluation introuvable (ID: " + evaluationId + ")"));

        // L'étudiant doit appartenir à l'une des promotions assignées à l'évaluation
        boolean promotionValide = etudiant.getPromotion() != null && evaluation.getPromotions().stream()
                .anyMatch(p -> p.getId().equals(etudiant.getPromotion().getId()));
        if (!promotionValide) {
            throw new AccesRefuseException("Vous n'êtes pas inscrit dans une promotion assignée à cette évaluation.");
        }

        // Verrou sur l'étudiant : deux démarrages simultanés (double clic, deux onglets) ne doivent pas créer
        // deux copies ; le second attend la fin du premier puis reprend la copie qu'il a créée
        etudiantRepository.findByIdForUpdate(etudiant.getId());

        // Vérifier si une soumission existe déjà (verrouillée : la clôture automatique peut la viser au même moment)
        Optional<Soumission> existanteOpt = soumissionRepository.findByEvaluationIdAndEtudiantIdForUpdate(evaluationId, etudiant.getId());
        Soumission soumission;

        if (existanteOpt.isPresent()) {
            soumission = existanteOpt.get();

            // Copie abandonnée puis rouverte après la marge : clôturée ici plutôt que renvoyée avec un temps nul,
            // sinon le chrono du front la soumettrait et lèverait une fausse alerte de soumission tardive
            if (soumission.getStatut() == StatutSoumission.EN_COURS) {
                LocalDateTime fin = finEpreuve(soumission);
                if (tempsEpreuveService.estDepassee(fin)) {
                    clotureCopiesService.cloturerExpiree(soumission, fin);
                    log.info("Clôture à la reprise de la soumission ID={} (temps écoulé)", soumission.getId());
                }
            }
            // Copie remise : statut seulement, pas de questions ni de réponses
            if (soumission.getStatut() != StatutSoumission.EN_COURS) {
                return soumissionMapper.versDetailSansQuestions(soumission);
            }
            log.info("Reprise de la soumission ID={} pour l'étudiant {}", soumission.getId(), userEmail);
        } else {
            verifierOuverte(evaluation, tempsEpreuveService.maintenant());
            soumission = new Soumission();
            soumission.setEvaluation(evaluation);
            soumission.setEtudiant(etudiant);
            soumission.setDateDebut(tempsEpreuveService.maintenant());
            soumission.setStatut(StatutSoumission.EN_COURS);
            soumission.setNbChangementsOnglet(0);
            // V2 : graine du sujet de la copie (tirage, mélange, paramètres), imprévisible d'un étudiant à l'autre
            soumission.setGraineSujet(GRAINES.nextLong());
            soumission = soumissionRepository.save(soumission);
            log.info("Création d'une nouvelle soumission ID={} pour l'étudiant {}", soumission.getId(), userEmail);
        }

        SoumissionDetailResponse reponse = completer(soumissionMapper.versDetail(soumission), soumission);
        // La session n'est jamais renvoyée ailleurs que par ce démarrage : la lire ne doit pas permettre de la reprendre
        reponse.setSessionPassation(gererSession ? attribuerSession(soumission, session) : null);
        return reponse;
    }

    /** Session de l'onglet qui compose : gardée si c'est la même, sinon remplacée (et signalée s'il y en avait une). */
    private String attribuerSession(Soumission soumission, String session) {
        String actuelle = soumission.getSessionPassation();
        if (session != null && session.equals(actuelle)) {
            return actuelle;
        }
        String nouvelle = UUID.randomUUID().toString();
        if (actuelle != null) {
            antiTricheService.signalerSessionMultiple(soumission);
            log.warn("[Anti-Triche] Copie ID={} reprise dans une autre session", soumission.getId());
        }
        soumission.setSessionPassation(nouvelle);
        soumissionRepository.save(soumission);
        return nouvelle;
    }

    /**
     * Refuse une action qui ne vient pas de la session active de la copie, en-tête absent compris : sans ce contrôle
     * strict, omettre X-Session-Passation contournait la session unique. Une copie sans session (créée avant la V2,
     * ou par le service sans onglet) n'est pas concernée.
     */
    private static void verifierSession(Soumission soumission, String session) {
        if (soumission.getSessionPassation() != null && !soumission.getSessionPassation().equals(session)) {
            throw new SessionRemplaceeException("Cette copie a été ouverte dans un autre onglet ou sur un autre appareil. "
                    + "Rechargez la page pour continuer ici.");
        }
    }

    /** V2 : règles d'anti-triche annoncées à l'étudiant (plein écran exigé, seuil de collage signalé). */
    private SoumissionDetailResponse completer(SoumissionDetailResponse reponse, Soumission soumission) {
        reponse.setPleinEcranExige(Boolean.TRUE.equals(soumission.getEvaluation().getPleinEcranExige()));
        reponse.setSeuilCollage(antiTricheService.seuilCollage());
        return reponse;
    }

    /** Conditions pour créer une copie : évaluation publiée ou en cours, entre ses dates d'ouverture et de fermeture. */
    private void verifierOuverte(Evaluation evaluation, LocalDateTime now) {
        if (now.isBefore(evaluation.getDateOuverture())) {
            throw new IllegalArgumentException("Cette évaluation n'est pas encore ouverte.");
        }
        if (now.isAfter(evaluation.getDateFermeture())) {
            throw new IllegalArgumentException("Cette évaluation est déjà clôturée.");
        }
        if (evaluation.getStatut() != StatutEvaluation.PUBLIEE && evaluation.getStatut() != StatutEvaluation.EN_COURS) {
            throw new IllegalArgumentException("Cette évaluation n'est pas accessible (statut : " + evaluation.getStatut() + ").");
        }
    }

    /**
     * Sauvegarde automatique des réponses (conforme au Diagramme de Séquence 2).
     */
    public SauvegardeResponse sauvegarderReponses(Long soumissionId, SauvegardeReponsesRequest request, String userEmail) {
        return sauvegarderReponses(soumissionId, request, userEmail, null);
    }

    /** V2 : sauvegarde depuis l'onglet {@code session} ; refusée (409 SESSION_REMPLACEE) si la copie a été reprise ailleurs. */
    public SauvegardeResponse sauvegarderReponses(Long soumissionId, SauvegardeReponsesRequest request, String userEmail, String session) {
        Etudiant etudiant = soumissionAccesService.etudiantConnecte(userEmail);
        Soumission soumission = soumissionAccesService.copieVerrouilleeDeLEtudiant(soumissionId, etudiant);
        if (soumission.getStatut() == StatutSoumission.EN_COURS) verifierSession(soumission, session);

        // 1. Vérifie statut == EN_COURS
        if (soumission.getStatut() != StatutSoumission.EN_COURS) {
            throw new SoumissionNonModifiableException("Action rejetée : la copie a déjà été soumise ou verrouillée.");
        }

        // 2. Vérifie !isExpiree() (fin du quiz comprise). Questions lues une fois, pour le quiz et l'enregistrement
        List<Question> questions = quizService.questionsDeLaCopie(soumission);
        List<QuestionQuiz> questionsQuiz = QuizService.questionsQuiz(questions);
        LocalDateTime finEpreuve = tempsEpreuveService.finEpreuve(soumission, questionsQuiz);
        if (tempsEpreuveService.estDepassee(finEpreuve)) {
            log.warn("Tentative de sauvegarde tardive rejetée pour soumission ID={}", soumissionId);
            throw new TempsEcouleException("Action rejetée : temps imparti expiré.");
        }

        // 3. Contrôle de version : refuse d'écraser des réponses enregistrées depuis un autre onglet ou appareil
        Integer versionAttendue = request.getVersionAttendue();
        if (versionAttendue != null && !versionAttendue.equals(soumission.getVersionReponses())) {
            throw new VersionObsoleteException(
                    "Votre copie a été modifiée depuis un autre onglet ou appareil. Rechargez-la avant de continuer.",
                    soumission.getVersionReponses());
        }

        // 4. Quiz chronométré : seule la réponse à la question en cours est enregistrée (ni retour en arrière,
        //    ni réponse en avance, ni réponse hors délai)
        List<ReponseItemDto> reponses = request.getReponses();
        if (!questionsQuiz.isEmpty()) {
            reponses = quizService.reponsesAutorisees(soumission, questionsQuiz, reponses);
        }

        // 5. Mise à jour ou création des réponses
        int nbSauvegardees = enregistrementReponsesService.enregistrer(soumission, reponses, questions);

        // 6. Nouvelle version des réponses (le verrou sur la copie garantit un incrément sans perte)
        int version = soumission.getVersionReponses() + 1;
        soumission.setVersionReponses(version);

        SauvegardeResponse reponse = new SauvegardeResponse(tempsEpreuveService.maintenant(),
                "Sauvegarde effectuée avec succès.", nbSauvegardees, version);
        reponse.setTempsRestantSecondes(tempsEpreuveService.tempsRestantSecondes(finEpreuve));
        return reponse;
    }

    /**
     * Soumission finale de la copie (conforme au Diagramme de Séquence 1).
     * Pas de rollback sur TempsEcouleException : le verrouillage de la copie et l'alerte doivent être persistés.
     */
    @Transactional(noRollbackFor = TempsEcouleException.class)
    public SoumissionResponse soumettreCopie(Long soumissionId, String userEmail) {
        return soumettreCopie(soumissionId, userEmail, null);
    }

    /** V2 : remise depuis l'onglet {@code session} ; refusée (409 SESSION_REMPLACEE) si la copie a été reprise ailleurs. */
    @Transactional(noRollbackFor = TempsEcouleException.class)
    public SoumissionResponse soumettreCopie(Long soumissionId, String userEmail, String session) {
        Etudiant etudiant = soumissionAccesService.etudiantConnecte(userEmail);
        Soumission soumission = soumissionAccesService.copieVerrouilleeDeLEtudiant(soumissionId, etudiant);

        if (soumission.getStatut() != StatutSoumission.EN_COURS) {
            return soumissionMapper.versResponse(soumission, "Cette copie a déjà été transmise.");
        }
        verifierSession(soumission, session);

        LocalDateTime now = tempsEpreuveService.maintenant();
        LocalDateTime finEpreuve = finEpreuve(soumission);

        // [Cas critique : Temps dépassé au-delà de la marge de tolérance]
        if (tempsEpreuveService.estDepassee(finEpreuve)) {
            // Le serveur fige la copie à l'état du dernier auto-save
            soumission.setStatut(StatutSoumission.SOUMIS);
            soumission.setDateRemise(finEpreuve);
            reserverCorrection(soumission, now);
            soumissionRepository.save(soumission);
            antiTricheService.signalerSoumissionTardive(soumission);

            // La copie figée est corrigée comme les autres (sinon elle resterait SOUMIS indéfiniment)
            correctionDeclencheur.apresCommit(soumission.getId());

            throw new TempsEcouleException("Temps dépassé au-delà de la marge de tolérance. Votre copie a été verrouillée à l'état de votre dernière sauvegarde.");
        }

        // [Cas Normal : Temps dans les clous ou dans la marge]
        soumission.setStatut(StatutSoumission.SOUMIS);
        soumission.setDateRemise(now);
        reserverCorrection(soumission, now);
        soumission = soumissionRepository.save(soumission);

        // Déclenche CorrectionService en arrière-plan (async), une fois le statut SOUMIS commité
        correctionDeclencheur.apresCommit(soumission.getId());

        return soumissionMapper.versResponse(soumission, "Copie soumise avec succès.");
    }

    /** La relance planifiée ne reprend la copie que si la correction lancée à la remise ne l'a pas prise en charge à temps (DS-12). */
    private static void reserverCorrection(Soumission soumission, LocalDateTime maintenant) {
        soumission.setProchaineTentativeLe(maintenant.plusMinutes(CorrectionService.DELAI_AVANT_RELANCE_MINUTES));
    }

    /**
     * Quiz chronométré : passe à la question suivante si la copie est encore sur `indexActuel` (un double clic
     * n'avance pas deux fois) et renvoie la copie sur sa nouvelle question.
     */
    public SoumissionDetailResponse passerQuestionSuivante(Long soumissionId, int indexActuel, String userEmail) {
        return passerQuestionSuivante(soumissionId, indexActuel, userEmail, null);
    }

    public SoumissionDetailResponse passerQuestionSuivante(Long soumissionId, int indexActuel, String userEmail, String session) {
        Etudiant etudiant = soumissionAccesService.etudiantConnecte(userEmail);
        Soumission soumission = soumissionAccesService.copieVerrouilleeDeLEtudiant(soumissionId, etudiant);
        if (soumission.getStatut() != StatutSoumission.EN_COURS) {
            throw new SoumissionNonModifiableException("Action rejetée : la copie a déjà été soumise ou verrouillée.");
        }
        verifierSession(soumission, session);
        List<QuestionQuiz> questionsQuiz = quizService.questionsQuiz(soumission);
        if (tempsEpreuveService.estDepassee(tempsEpreuveService.finEpreuve(soumission, questionsQuiz))) {
            throw new TempsEcouleException("Action rejetée : temps imparti expiré.");
        }
        if (questionsQuiz.isEmpty()) {
            throw new IllegalArgumentException("Cette évaluation n'est pas un quiz chronométré.");
        }
        quizService.passerALaSuivante(soumission, questionsQuiz, indexActuel);
        return completer(soumissionMapper.versDetail(soumission), soumission);
    }

    /**
     * Récupérer le détail d'une soumission. L'enseignant de l'évaluation et l'administrateur voient toujours
     * la copie complète ; l'étudiant ne reçoit les énoncés que pendant sa composition (copie EN_COURS dans
     * les temps), comme à la reprise (DS-10) : d'autres étudiants (tiers-temps) peuvent encore composer.
     */
    @Transactional(readOnly = true)
    public SoumissionDetailResponse getDetail(Long soumissionId, String userEmail) {
        return getDetail(soumissionId, userEmail, null);
    }

    /**
     * V2 : pendant la composition, l'étudiant ne reçoit les énoncés que depuis la session active de sa copie (en-tête
     * X-Session-Passation) ; sinon un second appareil lirait le sujet sans reprendre la copie, donc sans être signalé.
     */
    @Transactional(readOnly = true)
    public SoumissionDetailResponse getDetail(Long soumissionId, String userEmail, String session) {
        Soumission soumission = soumissionAccesService.copieConsultable(soumissionId, userEmail);
        boolean consulteeParSonEtudiant = soumission.getEtudiant().getEmail().equalsIgnoreCase(userEmail);
        boolean enComposition = soumission.getStatut() == StatutSoumission.EN_COURS
                && !tempsEpreuveService.estDepassee(finEpreuve(soumission));
        boolean sessionActive = soumission.getSessionPassation() == null || soumission.getSessionPassation().equals(session);
        if (consulteeParSonEtudiant && (!enComposition || !sessionActive)) {
            return soumissionMapper.versDetailSansQuestions(soumission);
        }
        // Enseignant ou administrateur : toute la copie, même d'un quiz (sa question en cours ne concerne que l'étudiant)
        return consulteeParSonEtudiant ? completer(soumissionMapper.versDetail(soumission), soumission)
                : soumissionMapper.versDetailComplet(soumission);
    }

    /** Fin de l'épreuve de cette copie : durée effective, fermeture et, pour un quiz, fin de sa dernière question. */
    private LocalDateTime finEpreuve(Soumission soumission) {
        return tempsEpreuveService.finEpreuve(soumission, quizService.questionsQuiz(soumission));
    }
}
