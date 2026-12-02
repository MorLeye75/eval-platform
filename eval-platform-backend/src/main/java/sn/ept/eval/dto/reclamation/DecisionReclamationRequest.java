package sn.ept.eval.dto.reclamation;

import jakarta.validation.constraints.Size;

/**
 * V2.1 — Décision de l'enseignant. Accepter : nouvelle note obligatoire (réponse facultative, ajoutée au motif de la
 * révision). Rejeter : réponse obligatoire, la note ne change pas.
 */
public record DecisionReclamationRequest(
        Double note,
        @Size(max = 400, message = "La réponse est limitée à 400 caractères") String reponse) {}
