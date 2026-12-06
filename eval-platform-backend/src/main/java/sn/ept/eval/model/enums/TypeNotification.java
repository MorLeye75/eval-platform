package sn.ept.eval.model.enums;

public enum TypeNotification {
    RESULTAT_PUBLIE,
    EVALUATION_OUVERTE,
    CORRECTION_VALIDEE,
    /** V2 : une note revue après la publication des résultats. */
    NOTE_REVISEE,
    /** V2.1 : un étudiant a déposé une réclamation (destinataire : l'enseignant de l'évaluation). */
    RECLAMATION_DEPOSEE,
    /** V2.1 : la réclamation a été rejetée, avec une réponse (une réclamation acceptée envoie NOTE_REVISEE). */
    RECLAMATION_TRAITEE
}
