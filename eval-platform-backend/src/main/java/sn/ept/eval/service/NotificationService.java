package sn.ept.eval.service;

import sn.ept.eval.model.Evaluation;
import sn.ept.eval.model.Reclamation;
import sn.ept.eval.model.Soumission;

/**
 * Notifications internes de la plateforme (DS-15). Les trois événements que le module enseignant déclenche ;
 * la création des notifications elle-même (destinataires, contenu, stockage) est le travail du module de Mor.
 *
 * <p>Les implémentations doivent être appelées <b>dans la transaction de l'événement</b> : si l'événement est
 * annulé, ses notifications le sont aussi. Tant qu'aucune implémentation n'est enregistrée, la plateforme utilise
 * {@link NotificationParDefautConfig.NotificationServiceParDefaut}, qui ne fait rien.
 */
public interface NotificationService {

    /** Une évaluation vient de passer à EN_COURS : prévenir les étudiants de ses promotions (DS-05). */
    void evaluationOuverte(Evaluation evaluation);

    /** Les résultats d'une évaluation viennent d'être publiés : une notification par copie déjà notée (DS-07). */
    void resultatsPublies(Evaluation evaluation);

    /** Une copie notée après la publication des résultats l'est maintenant : prévenir son étudiant (DS-08). */
    void resultatPublie(Soumission copie);

    /**
     * V2 : une note de la copie a été revue après la publication des résultats (réclamation, erreur de correction) ;
     * prévenir son étudiant, avec l'ancienne et la nouvelle note finale.
     */
    void noteRevisee(Soumission copie, double ancienneNoteFinale, double nouvelleNoteFinale);

    /** V2.1 : un étudiant vient de déposer une réclamation ; prévenir l'enseignant de l'évaluation. */
    default void reclamationDeposee(Reclamation reclamation) {}

    /** V2.1 : la réclamation est rejetée, la note est maintenue ; prévenir l'étudiant (réponse lisible dans sa copie). */
    default void reclamationRejetee(Reclamation reclamation) {}
}
