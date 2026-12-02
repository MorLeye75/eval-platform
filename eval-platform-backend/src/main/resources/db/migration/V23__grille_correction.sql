-- V2.1 : grille de correction d'une question ouverte, rédigée par l'enseignant et transmise au modèle d'IA avec
-- l'énoncé. Jamais montrée à l'étudiant. Peut utiliser les paramètres de la question ({{a+b}}).
alter table questions_ouvertes add column grille_correction text;
