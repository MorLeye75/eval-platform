-- V2 : une note peut être revue après la publication des résultats ; l'étudiant reçoit une notification NOTE_REVISEE.
alter table notifications drop constraint if exists notifications_type_check;
alter table notifications add constraint notifications_type_check
    check (type in ('RESULTAT_PUBLIE', 'EVALUATION_OUVERTE', 'CORRECTION_VALIDEE', 'NOTE_REVISEE'));
