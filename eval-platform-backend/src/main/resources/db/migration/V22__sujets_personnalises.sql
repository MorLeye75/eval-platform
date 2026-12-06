-- V2 : sujet propre à chaque copie.
-- Options de l'évaluation : mélange des questions, des choix, tirage d'un nombre de questions.
alter table evaluations add column melanger_questions boolean not null default false;
alter table evaluations add column melanger_choix boolean not null default false;
alter table evaluations add column nombre_questions_tirees integer;

-- Paramètres d'une question (« a=2..9; b=1..5 »), utilisés dans l'énoncé et les choix en {{a+b}}.
alter table questions add column parametres text;

-- Graine du sujet de chaque copie (null : copie d'avant la V2, sujet commun).
alter table soumissions add column graine_sujet bigint;
