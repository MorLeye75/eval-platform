import { creerEvaluation, detailEvaluationEnseignant } from "@/lib/evaluationsEnseignant"
import type {
  EvaluationEnseignantApi,
  EvaluationRequete,
  QuestionApi,
  QuestionRequete,
} from "@/lib/evaluationsEnseignant"
import type { BrouillonEvaluation, QuestionLocal } from "./brouillon"

// Passage entre le brouillon de l'assistant (champs de formulaire) et le contrat de l'API (DS-03).

/** ISO 8601 du serveur → valeur d'un <input type="datetime-local"> (AAAA-MM-JJTHH:mm). */
export function versDateTimeLocal(iso: string) {
  return iso.slice(0, 16)
}

function questionVersRequete(q: QuestionLocal): QuestionRequete {
  const base = {
    type: q.type, enonce: q.enonce.trim(), points: q.points,
    // V2 : paramètres envoyés seulement s'ils sont renseignés
    ...(q.parametres?.trim() ? { parametres: q.parametres.trim() } : {}),
  }
  if (q.type === "QCM" || q.type === "QUIZ_CHRONOMETREE") {
    return {
      ...base,
      estChoixMultiple: q.estChoixMultiple ?? false,
      ...(q.type === "QUIZ_CHRONOMETREE" ? { dureeQuestion: q.dureeQuestion ?? 30 } : {}),
      // Barème négatif : envoyé seulement s'il est fixé (absent = 0 pour le serveur)
      ...(q.penalite ? { penalite: q.penalite } : {}),
      choix: (q.choix ?? []).map((c) => ({ texte: c.texte.trim(), estCorrect: c.estCorrect })),
    }
  }
  if (q.type === "CODE") {
    return {
      ...base,
      // Entrée facultative : un champ vide est envoyé comme absent (le programme ne lit rien)
      casTests: (q.casTests ?? []).map((c) => ({
        entree: c.entree === "" ? null : c.entree,
        sortieAttendue: c.sortieAttendue,
        estMasque: c.estMasque,
      })),
    }
  }
  // V2.1 : grille de correction des questions ouvertes, envoyée seulement si elle est renseignée
  return { ...base, ...(q.grilleCorrection?.trim() ? { grilleCorrection: q.grilleCorrection.trim() } : {}) }
}

/** Corps du POST de création ou du PUT de modification. L'ordre des questions est leur position. */
export function versRequete(brouillon: BrouillonEvaluation): EvaluationRequete {
  const { infos, questions } = brouillon
  return {
    titre: infos.titre.trim(),
    description: infos.description,
    dureeStandard: infos.duree,
    dateOuverture: infos.dateOuverture,
    dateFermeture: infos.dateFermeture,
    promotionIds: infos.promotionIds,
    // V2 : options de surveillance envoyées seulement si elles sont choisies
    ...(infos.pleinEcranExige ? { pleinEcranExige: true } : {}),
    ...(infos.melangerQuestions ? { melangerQuestions: true } : {}),
    ...(infos.melangerChoix ? { melangerChoix: true } : {}),
    ...(infos.nombreQuestionsTirees ? { nombreQuestionsTirees: infos.nombreQuestionsTirees } : {}),
    questions: questions.map(questionVersRequete),
  }
}

function questionVersLocale(q: QuestionApi, index: number): QuestionLocal {
  // Identifiants locaux uniques : ils ne servent qu'aux clés React et aux sélections de l'assistant
  const localId = index + 1
  const base = { localId, type: q.type, enonce: q.enonce, points: q.points, ...(q.parametres ? { parametres: q.parametres } : {}) }
  if (q.type === "QCM" || q.type === "QUIZ_CHRONOMETREE") {
    return {
      ...base,
      estChoixMultiple: q.estChoixMultiple ?? false,
      ...(q.type === "QUIZ_CHRONOMETREE" ? { dureeQuestion: q.dureeQuestion ?? 30 } : {}),
      ...(q.penalite ? { penalite: q.penalite } : {}),
      choix: q.choix.map((c, i) => ({ id: (index + 1) * 1000 + i + 1, texte: c.texte, estCorrect: c.estCorrect })),
    }
  }
  if (q.type === "CODE") {
    return {
      ...base,
      casTests: q.casTests.map((c, i) => ({
        id: (index + 1) * 1000 + i + 1,
        entree: c.entree ?? "",
        sortieAttendue: c.sortieAttendue,
        estMasque: c.estMasque,
      })),
    }
  }
  return { ...base, ...(q.grilleCorrection ? { grilleCorrection: q.grilleCorrection } : {}) }
}

/**
 * Brouillon d'édition construit depuis le détail renvoyé par le serveur. Seul un brouillon est modifiable : le
 * statut initial reste « brouillon » tant que l'enseignant ne choisit pas de publier.
 */
export function versBrouillon(evaluation: EvaluationEnseignantApi): BrouillonEvaluation {
  return {
    evaluationId: evaluation.id,
    infos: {
      titre: evaluation.titre,
      description: evaluation.description ?? "",
      duree: evaluation.dureeStandard,
      dateOuverture: versDateTimeLocal(evaluation.dateOuverture),
      dateFermeture: versDateTimeLocal(evaluation.dateFermeture),
      statut: "BROUILLON",
      promotionIds: evaluation.promotionIds,
      ...(evaluation.pleinEcranExige ? { pleinEcranExige: true } : {}),
      ...(evaluation.melangerQuestions ? { melangerQuestions: true } : {}),
      ...(evaluation.melangerChoix ? { melangerChoix: true } : {}),
      ...(evaluation.nombreQuestionsTirees ? { nombreQuestionsTirees: evaluation.nombreQuestionsTirees } : {}),
    },
    questions: [...evaluation.questions].sort((a, b) => a.ordre - b.ordre).map(questionVersLocale),
  }
}

const PREFIXE_COPIE = "Copie de "
const TITRE_MAX = 255

/** Titre d'une copie : « Copie de » + titre, tronqué à la limite du serveur (255 caractères). */
export function titreDeCopie(titre: string) {
  return (PREFIXE_COPIE + titre).slice(0, TITRE_MAX)
}

/**
 * Duplique une évaluation en un nouveau brouillon (DS-03) avec les routes existantes : le détail est relu, puis recréé.
 * Reprend titre, description, durée, dates, promotions et questions ; ni tiers-temps, ni copies, ni notes, ni résultats.
 */
export async function dupliquerEvaluation(id: number) {
  const detail = await detailEvaluationEnseignant(id)
  const requete = versRequete(versBrouillon(detail))
  return creerEvaluation({ ...requete, titre: titreDeCopie(detail.titre) })
}
