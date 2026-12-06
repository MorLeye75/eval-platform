-- V2 : anti-triche renforcé.
-- Nature de chaque alerte (les anciennes sont classées d'après leur description).
alter table alertes_anti_triche add column type varchar(32);
update alertes_anti_triche set type = case
    when description like 'Soumission tardive%' then 'SOUMISSION_TARDIVE'
    else 'CHANGEMENT_ONGLET' end;
alter table alertes_anti_triche alter column type set not null;
alter table alertes_anti_triche add constraint alertes_anti_triche_type_check
    check (type in ('CHANGEMENT_ONGLET', 'SOUMISSION_TARDIVE', 'COLLAGE_EXTERNE', 'ECRAN_ETENDU', 'SESSION_MULTIPLE'));
create index idx_alertes_soumission_type on alertes_anti_triche (soumission_id, type);

-- Une seule session de passation active par copie : identifiant de l'onglet qui compose.
alter table soumissions add column session_passation varchar(36);

-- Plein écran exigé pendant l'épreuve (choix de l'enseignant).
alter table evaluations add column plein_ecran_exige boolean not null default false;
