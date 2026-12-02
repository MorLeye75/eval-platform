package sn.ept.eval.dto.correction;

import java.util.List;

/**
 * V2.1 — Mesure de l'IA sur les propositions déjà décidées par l'enseignant : la note retenue (note finale, révisions
 * comprises) est comparée à la note proposée. Les moyennes sont absentes tant qu'aucune proposition n'est décidée.
 *
 * @param accepteesTelles   note retenue égale à la note proposée
 * @param notesChangees     note retenue différente (validée avec une autre note, ou rejetée)
 * @param rejetees          propositions rejetées par l'enseignant (une rejetée peut garder la même note)
 * @param tauxAcceptation   accepteesTelles / decidees, entre 0 et 1
 * @param ecartMoyen        moyenne de |proposée − retenue|, en points
 * @param biais             moyenne de (proposée − retenue) : positif = l'IA note trop haut, négatif = trop bas
 * @param ecartsImportants  propositions dont l'écart dépasse le quart du barème de la question
 */
public record MesureIAResponse(long decidees, long enAttente, long accepteesTelles, long notesChangees, long rejetees,
                               Double tauxAcceptation, Double ecartMoyen, Double biais, long ecartsImportants,
                               List<ParQuestion> questions) {

    /** Mêmes indicateurs pour une question (énoncé tel qu'écrit par l'enseignant, gabarits compris). */
    public record ParQuestion(Long questionId, Long evaluationId, String evaluation, String enonce, double pointsMax,
                              long decidees, double ecartMoyen, double biais) {}
}
