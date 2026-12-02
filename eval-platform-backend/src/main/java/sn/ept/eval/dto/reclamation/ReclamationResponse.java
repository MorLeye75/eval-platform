package sn.ept.eval.dto.reclamation;

import sn.ept.eval.model.enums.StatutReclamation;

import java.time.LocalDateTime;

/**
 * V2.1 — Réclamation vue par l'étudiant ou par l'enseignant. {@code question} : l'énoncé tel que l'étudiant l'a lu ;
 * {@code reponse} : sa réponse (texte, code, ou choix cochés).
 */
public record ReclamationResponse(Long id, Long soumissionId, Long evaluationId, String evaluation, String etudiant,
                                  Long questionId, Integer numeroQuestion, String question, String reponse,
                                  double pointsMax, String motif, StatutReclamation statut, LocalDateTime deposeeLe,
                                  double noteAvant, Double noteApres, Double noteActuelle, String reponseEnseignant,
                                  LocalDateTime traiteeLe) {}
