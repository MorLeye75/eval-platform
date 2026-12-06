-- Revue V2.1 : index des recherches fréquentes et des clés étrangères ajoutées en V18, V20 et V24.
-- Index ordinaires (pas d'index partiels) : valables sur PostgreSQL comme sur H2 (tests).

-- Réclamations reçues par l'enseignant, filtrées par état et triées par date de dépôt
create index idx_reclamations_statut on reclamations (statut, deposee_le);
-- Clés étrangères vers les comptes (suppression ou recherche d'un compte sans parcourir toute la table)
create index idx_reclamations_traitee_par on reclamations (traitee_par_id);
create index idx_revisions_note_auteur on revisions_note (auteur_id);
create index idx_parametres_systeme_modifie_par on parametres_systeme (modifie_par_id);
create index idx_historique_parametres_auteur on historique_parametres (auteur_id);
