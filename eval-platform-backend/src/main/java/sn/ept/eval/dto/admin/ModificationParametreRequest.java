package sn.ept.eval.dto.admin;

/** V2 — Nouvelle valeur d'un paramètre, avec le motif du changement (obligatoire, gardé dans l'historique). */
public record ModificationParametreRequest(Integer valeur, String motif) {}
