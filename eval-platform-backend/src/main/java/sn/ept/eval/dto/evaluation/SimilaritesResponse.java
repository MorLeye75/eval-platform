package sn.ept.eval.dto.evaluation;

import java.util.List;

/**
 * V2.1 — Copies qui se ressemblent dans une évaluation : un indice à examiner, jamais une preuve ni une sanction.
 *
 * @param copiesComparees copies remises prises en compte (les copies en cours ne sont pas comparées)
 */
public record SimilaritesResponse(Long evaluationId, int copiesComparees, List<Paire> paires) {

    /** Nature de la ressemblance. */
    public enum Nature { CODE, TEXTE, QCM }

    /** Force de la ressemblance : FORTE mérite un examen, NOTABLE une lecture attentive. */
    public enum Niveau { FORTE, NOTABLE }

    /**
     * @param questionId null pour les QCM (ressemblance sur l'ensemble des mauvaises réponses)
     * @param score      entre 0 et 1 (part commune du code ou du texte ; pour les QCM, part des mauvaises réponses identiques)
     */
    public record Paire(Long copieA, String etudiantA, Long copieB, String etudiantB, Nature nature, Long questionId,
                        Integer numeroQuestion, double score, Niveau niveau, String explication) {}
}
