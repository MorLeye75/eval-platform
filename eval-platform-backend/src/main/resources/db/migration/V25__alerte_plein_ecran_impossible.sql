-- Revue V2.1 : plein écran exigé mais impossible sur l'appareil (Safari sur iPhone, navigateur qui le refuse).
-- L'étudiant compose sans plein écran ; l'enseignant en est informé par cette alerte, une fois par copie.
alter table alertes_anti_triche drop constraint if exists alertes_anti_triche_type_check;
alter table alertes_anti_triche add constraint alertes_anti_triche_type_check
    check (type in ('CHANGEMENT_ONGLET', 'SOUMISSION_TARDIVE', 'COLLAGE_EXTERNE', 'ECRAN_ETENDU', 'SESSION_MULTIPLE',
                    'PLEIN_ECRAN_IMPOSSIBLE'));
