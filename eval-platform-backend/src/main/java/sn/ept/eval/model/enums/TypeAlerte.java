package sn.ept.eval.model.enums;

/** Nature d'une alerte anti-triche (V2). Toujours un indice pour l'enseignant, jamais une sanction automatique. */
public enum TypeAlerte {
    /** Changements d'onglet ou de fenêtre, sorties du plein écran (seuils 3 et 5). */
    CHANGEMENT_ONGLET,
    /** Remise au-delà de la marge de tolérance (copie figée au dernier auto-save). */
    SOUMISSION_TARDIVE,
    /** Texte collé dans une réponse sans avoir été copié dans l'épreuve (longueur au-delà du seuil). */
    COLLAGE_EXTERNE,
    /** Second écran branché pendant l'épreuve (navigateurs qui l'indiquent). */
    ECRAN_ETENDU,
    /** Copie ouverte dans un autre onglet ou sur un autre appareil : l'ancienne session est coupée. */
    SESSION_MULTIPLE,
    /** Plein écran exigé mais impossible sur l'appareil (iPhone, refus du navigateur) : l'étudiant compose sans. */
    PLEIN_ECRAN_IMPOSSIBLE
}
