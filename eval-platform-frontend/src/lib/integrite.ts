import { api } from "@/lib/axios"

// V2.1 — Intégrité des copies : comparaison des copies et indice d'intégrité expliqué. Des indices pour décider s'il
// faut regarder une copie de plus près ; aucune sanction automatique, aucune note ne change.

export type NatureSimilarite = "CODE" | "TEXTE" | "QCM"
export type NiveauSimilarite = "FORTE" | "NOTABLE"
export type NiveauIntegrite = "RIEN_A_SIGNALER" | "A_REGARDER" | "A_EXAMINER"

export interface PaireSimilaireApi {
  copieA: number
  etudiantA: string
  copieB: number
  etudiantB: string
  nature: NatureSimilarite
  questionId: number | null
  numeroQuestion: number | null
  /** Entre 0 et 1. */
  score: number
  niveau: NiveauSimilarite
  explication: string
}

export interface SimilaritesApi {
  evaluationId: number
  copiesComparees: number
  paires: PaireSimilaireApi[]
}

export interface MotifIntegriteApi {
  /** Moment de la détection ; null pour une ressemblance (constatée après la remise). */
  date: string | null
  /** Type d'alerte (CHANGEMENT_ONGLET, COLLAGE_EXTERNE…) ou SIMILARITE. */
  categorie: string
  description: string
  poids: number
  /** Ressemblance : la copie comparée. */
  autreCopie: number | null
}

export interface IndiceCopieApi {
  soumissionId: number
  etudiant: string
  niveau: NiveauIntegrite
  points: number
  motifs: MotifIntegriteApi[]
}

export interface IntegriteApi {
  evaluationId: number
  copies: IndiceCopieApi[]
}

export const LIBELLES_NIVEAU: Record<NiveauIntegrite, string> = {
  RIEN_A_SIGNALER: "Rien à signaler",
  A_REGARDER: "À regarder",
  A_EXAMINER: "À examiner",
}

export const LIBELLES_NATURE: Record<NatureSimilarite, string> = {
  CODE: "Code",
  TEXTE: "Réponse rédigée",
  QCM: "Mauvaises réponses aux QCM",
}

export const LIBELLES_CATEGORIE: Record<string, string> = {
  CHANGEMENT_ONGLET: "Sorties de l'épreuve",
  SOUMISSION_TARDIVE: "Remise tardive",
  COLLAGE_EXTERNE: "Collage venu de l'extérieur",
  ECRAN_ETENDU: "Second écran",
  SESSION_MULTIPLE: "Copie ouverte ailleurs",
  PLEIN_ECRAN_IMPOSSIBLE: "Plein écran impossible",
  SIMILARITE: "Ressemblance avec une autre copie",
}

export const cleIntegrite = (evaluationId: number) => ["enseignant-integrite", evaluationId] as const
export const cleSimilarites = (evaluationId: number) => ["enseignant-similarites", evaluationId] as const
export const cleIntegriteCopie = (soumissionId: number) => ["enseignant-integrite-copie", soumissionId] as const

export async function lireSimilarites(evaluationId: number) {
  const { data } = await api.get<SimilaritesApi>(`/enseignant/evaluations/${evaluationId}/similarites`)
  return data
}

export async function lireIntegrite(evaluationId: number) {
  const { data } = await api.get<IntegriteApi>(`/enseignant/evaluations/${evaluationId}/integrite`)
  return data
}

export async function lireIntegriteCopie(soumissionId: number) {
  const { data } = await api.get<IndiceCopieApi>(`/enseignant/soumissions/${soumissionId}/integrite`)
  return data
}
