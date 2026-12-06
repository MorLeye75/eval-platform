package sn.ept.eval.dto.reclamation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** V2.1 — Dépôt d'une réclamation par l'étudiant, sur une question de sa copie. */
public record ReclamationRequest(
        @NotNull(message = "La copie est obligatoire") Long soumissionId,
        @NotNull(message = "La question est obligatoire") Long questionId,
        @NotBlank(message = "Expliquez votre réclamation")
        @Size(min = 10, max = 2000, message = "La réclamation fait entre 10 et 2000 caractères") String motif) {}
