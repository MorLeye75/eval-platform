package sn.ept.eval.dto.evaluation;

import java.time.LocalDateTime;
import java.util.List;

/**
 * V2.1 — Indice d'intégrité des copies d'une évaluation. Chaque copie reçoit un niveau, toujours accompagné de ses
 * motifs datés et de leur poids : l'enseignant voit pourquoi, et décide. Aucune sanction n'est automatique.
 */
public record IntegriteResponse(Long evaluationId, List<IndiceCopie> copies) {

    public enum Niveau { RIEN_A_SIGNALER, A_REGARDER, A_EXAMINER }

    /**
     * @param points somme des poids des motifs (0 : rien à signaler, 1 ou 2 : à regarder, 3 et plus : à examiner)
     */
    public record IndiceCopie(Long soumissionId, String etudiant, Niveau niveau, int points, List<Motif> motifs) {}

    /**
     * @param date       moment de la détection (null pour une ressemblance, constatée après la remise)
     * @param categorie  type d'alerte (CHANGEMENT_ONGLET, COLLAGE_EXTERNE…) ou SIMILARITE
     * @param autreCopie pour une ressemblance : la copie qui ressemble (pour ouvrir les deux)
     */
    public record Motif(LocalDateTime date, String categorie, String description, int poids, Long autreCopie) {}
}
