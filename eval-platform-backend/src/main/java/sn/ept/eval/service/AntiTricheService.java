package sn.ept.eval.service;

import sn.ept.eval.dto.soumission.SignalementRequest;
import sn.ept.eval.model.enums.ParametreModifiable;
import sn.ept.eval.model.enums.TypeAlerte;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.ept.eval.model.AlerteAntiTriche;
import sn.ept.eval.model.Etudiant;
import sn.ept.eval.model.Soumission;
import sn.ept.eval.model.enums.NiveauAlerte;
import sn.ept.eval.model.enums.StatutSoumission;
import sn.ept.eval.exception.SessionRemplaceeException;
import sn.ept.eval.repository.AlerteAntiTricheRepository;
import sn.ept.eval.repository.SoumissionRepository;

/**
 * Détection et journalisation des comportements suspects pendant une épreuve :
 * changements d'onglet / sorties de plein écran et soumissions hors délai ; V2 : collage venu de l'extérieur,
 * écran étendu et copie ouverte dans une autre session.
 */
@Service
@Transactional
public class AntiTricheService {

    private static final Logger log = LoggerFactory.getLogger(AntiTricheService.class);

    public static final int SEUIL_ALERTE_MODEREE = 3;
    public static final int SEUIL_ALERTE_ELEVEE = 5;
    /** V2 : au-delà, les collages d'une même copie ne lèvent plus d'alerte. */
    public static final int COLLAGES_MAX = 20;
    /** Revue : alertes « copie ouverte ailleurs » retenues au plus par copie. */
    public static final int SESSIONS_MULTIPLES_MAX = 20;

    private final SoumissionRepository soumissionRepository;
    private final AlerteAntiTricheRepository alerteAntiTricheRepository;
    private final SoumissionAccesService soumissionAccesService;
    private final TempsEpreuveService tempsEpreuveService;
    private final Reglages reglages;

    /** Valeurs du code pour les paramètres (tests unitaires). */
    public AntiTricheService(SoumissionRepository soumissionRepository,
                             AlerteAntiTricheRepository alerteAntiTricheRepository,
                             SoumissionAccesService soumissionAccesService,
                             TempsEpreuveService tempsEpreuveService) {
        this(soumissionRepository, alerteAntiTricheRepository, soumissionAccesService, tempsEpreuveService, Reglages.PAR_DEFAUT);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public AntiTricheService(SoumissionRepository soumissionRepository,
                             AlerteAntiTricheRepository alerteAntiTricheRepository,
                             SoumissionAccesService soumissionAccesService,
                             TempsEpreuveService tempsEpreuveService, Reglages reglages) {
        this.reglages = reglages;
        this.soumissionRepository = soumissionRepository;
        this.alerteAntiTricheRepository = alerteAntiTricheRepository;
        this.soumissionAccesService = soumissionAccesService;
        this.tempsEpreuveService = tempsEpreuveService;
    }

    /**
     * Journaliser une sortie d'écran / changement d'onglet signalé par le navigateur de l'étudiant.
     * Une alerte est levée au franchissement de chaque seuil (et non à chaque événement suivant).
     */
    /** @return le nombre de sorties enregistrées pour la copie (référence pour l'affichage côté étudiant) */
    public int enregistrerChangementOnglet(Long soumissionId, String userEmail) {
        return enregistrerChangementOnglet(soumissionId, userEmail, null);
    }

    public int enregistrerChangementOnglet(Long soumissionId, String userEmail, String session) {
        Etudiant etudiant = soumissionAccesService.etudiantConnecte(userEmail);
        // Verrou pessimiste : des signalements simultanés ne doivent pas perdre d'incrément
        Soumission soumission = soumissionRepository.findByIdForUpdate(soumissionId)
                .orElseThrow(() -> SoumissionAccesService.soumissionIntrouvable(soumissionId));
        soumissionAccesService.verifierProprietaire(soumission, etudiant);
        if (soumission.getStatut() == StatutSoumission.EN_COURS) {
            verifierSession(soumission, session);
        }

        int actuel = soumission.getNbChangementsOnglet() != null ? soumission.getNbChangementsOnglet() : 0;
        if (soumission.getStatut() != StatutSoumission.EN_COURS) {
            return actuel;
        }

        int nb = actuel + 1;
        soumission.setNbChangementsOnglet(nb);
        soumissionRepository.save(soumission);

        if (nb == SEUIL_ALERTE_MODEREE || nb == SEUIL_ALERTE_ELEVEE) {
            lever(soumission, TypeAlerte.CHANGEMENT_ONGLET, nb == SEUIL_ALERTE_ELEVEE ? NiveauAlerte.ELEVE : NiveauAlerte.MODERE,
                    // Un indice, pas une accusation : la supervision affiche « des indices, pas des preuves » au-dessus
                    "Indice à vérifier : " + nb + " changements d'onglets ou sorties de plein écran détectés.");
        }
        return nb;
    }

    /** Soumission reçue au-delà de la marge de tolérance (copie figée à son dernier auto-save). */
    public void signalerSoumissionTardive(Soumission soumission) {
        log.warn("[Anti-Triche] Dépassement temporel critique pour la soumission ID={}", soumission.getId());
        lever(soumission, TypeAlerte.SOUMISSION_TARDIVE, NiveauAlerte.ELEVE,
                "Soumission tardive : le temps imparti a été dépassé au-delà de la marge de tolérance.");
    }

    // ------------------------------------------------------------------ V2

    /**
     * Signalement envoyé par le navigateur (collage venu de l'extérieur, écran étendu). Ignoré si la copie n'est plus
     * en cours. Le collage n'est retenu qu'à partir du seuil choisi par l'administrateur, et au plus
     * {@value #COLLAGES_MAX} fois par copie (un étudiant qui colle sans cesse ne noie pas la supervision) ; l'écran
     * étendu, une fois par copie.
     *
     * @return true si une alerte a été levée
     */
    public boolean signaler(Long soumissionId, SignalementRequest signalement, String userEmail) {
        return signaler(soumissionId, signalement, userEmail, null);
    }

    public boolean signaler(Long soumissionId, SignalementRequest signalement, String userEmail, String session) {
        TypeAlerte type;
        try {
            type = TypeAlerte.valueOf(signalement.type());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new IllegalArgumentException("Type de signalement inconnu : " + signalement.type());
        }
        if (type != TypeAlerte.COLLAGE_EXTERNE && type != TypeAlerte.ECRAN_ETENDU && type != TypeAlerte.PLEIN_ECRAN_IMPOSSIBLE) {
            throw new IllegalArgumentException("Ce type ne se signale pas depuis le navigateur : " + type);
        }
        Etudiant etudiant = soumissionAccesService.etudiantConnecte(userEmail);
        // Verrou : deux signalements simultanés ne dépassent pas les plafonds
        Soumission soumission = soumissionAccesService.copieVerrouilleeDeLEtudiant(soumissionId, etudiant);
        if (soumission.getStatut() != StatutSoumission.EN_COURS) {
            return false;
        }
        verifierSession(soumission, session);
        long deja = alerteAntiTricheRepository.countBySoumissionIdAndType(soumission.getId(), type);
        if (type == TypeAlerte.ECRAN_ETENDU) {
            if (deja > 0) return false;
            lever(soumission, type, NiveauAlerte.MODERE,
                    "Écran étendu détecté : un second écran est branché pendant l'épreuve.");
            return true;
        }
        // Revue : plein écran impossible sur l'appareil ; l'étudiant compose quand même, l'enseignant le sait
        if (type == TypeAlerte.PLEIN_ECRAN_IMPOSSIBLE) {
            if (deja > 0) return false;
            lever(soumission, type, NiveauAlerte.INFO,
                    "Plein écran impossible sur l'appareil de l'étudiant : l'épreuve a été composée sans plein écran.");
            return true;
        }
        int longueur = signalement.longueur() == null ? 0 : signalement.longueur();
        if (longueur < reglages.valeur(ParametreModifiable.COLLAGE_SIGNALE_CARACTERES) || deja >= COLLAGES_MAX) {
            return false;
        }
        String ou = signalement.questionId() == null ? "" : questionDeLaCopie(soumission, signalement.questionId());
        lever(soumission, type, NiveauAlerte.MODERE,
                "Collage de " + longueur + " caractères venus de l'extérieur de l'épreuve" + ou + ".");
        return true;
    }

    /** « (question 3) » si la question appartient bien à l'évaluation de la copie, sinon rien. */
    private String questionDeLaCopie(Soumission soumission, Long questionId) {
        return soumission.getEvaluation().getQuestions().stream()
                .filter(q -> q.getId().equals(questionId) && q.getOrdre() != null)
                .findFirst().map(q -> " (question " + q.getOrdre() + ")").orElse("");
    }

    /** Longueur à partir de laquelle un collage venu de l'extérieur est signalé (choix de l'administrateur). */
    public int seuilCollage() {
        return reglages.valeur(ParametreModifiable.COLLAGE_SIGNALE_CARACTERES);
    }

    /** La copie vient d'être ouverte dans un autre onglet ou sur un autre appareil : l'ancienne session est coupée. */
    public void signalerSessionMultiple(Soumission soumission) {
        // Plafonnée comme les collages : rouvrir la copie en boucle ne noie pas la supervision ni la base
        if (alerteAntiTricheRepository.countBySoumissionIdAndType(soumission.getId(), TypeAlerte.SESSION_MULTIPLE) >= SESSIONS_MULTIPLES_MAX) {
            return;
        }
        lever(soumission, TypeAlerte.SESSION_MULTIPLE, NiveauAlerte.MODERE,
                "Copie ouverte dans un autre onglet ou sur un autre appareil pendant l'épreuve.");
    }

    /** Même règle que la sauvegarde : une copie qui a une session n'accepte que cette session. */
    private static void verifierSession(Soumission soumission, String session) {
        if (soumission.getSessionPassation() != null && !soumission.getSessionPassation().equals(session)) {
            throw new SessionRemplaceeException("Cette copie a été ouverte dans un autre onglet ou sur un autre appareil. "
                    + "Rechargez la page pour continuer ici.");
        }
    }

    private void lever(Soumission soumission, TypeAlerte type, NiveauAlerte niveau, String description) {
        AlerteAntiTriche alerte = new AlerteAntiTriche(description, niveau, soumission);
        alerte.setType(type);
        alerte.setDateDetection(tempsEpreuveService.maintenant());
        alerteAntiTricheRepository.save(alerte);
    }
}
