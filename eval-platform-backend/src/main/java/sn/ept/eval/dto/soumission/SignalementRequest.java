package sn.ept.eval.dto.soumission;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * V2 — Signalement anti-triche envoyé par le navigateur pendant l'épreuve. Jamais le texte collé : seulement sa
 * longueur et la question concernée.
 *
 * @param type       {@code COLLAGE_EXTERNE}, {@code ECRAN_ETENDU} ou {@code PLEIN_ECRAN_IMPOSSIBLE}
 * @param longueur   nombre de caractères collés (collage)
 * @param questionId question dans laquelle le texte a été collé, si connue
 */
public record SignalementRequest(@NotNull String type, @Min(0) @Max(1_000_000) Integer longueur, Long questionId) {}
