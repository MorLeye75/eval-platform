import { api } from "@/lib/axios"

// V2.1 — Réclamations sur une question précise. L'étudiant réclame une fois par question, après la publication et
// dans le délai fixé par l'administrateur ; l'enseignant accepte (la note est revue) ou rejette avec une réponse.

export type StatutReclamation = "EN_ATTENTE" | "ACCEPTEE" | "REJETEE"

export interface ReclamationApi {
  id: number
  soumissionId: number
  evaluationId: number
  evaluation: string
  etudiant: string
  questionId: number
  numeroQuestion: number | null
  /** Énoncé tel que l'étudiant l'a lu. */
  question: string
  /** Sa réponse : texte, code ou choix cochés. */
  reponse: string | null
  pointsMax: number
  motif: string
  statut: StatutReclamation
  deposeeLe: string
  noteAvant: number
  noteApres: number | null
  noteActuelle: number | null
  reponseEnseignant: string | null
  traiteeLe: string | null
}

export const MOTIF_MIN = 10
export const MOTIF_MAX = 2000
export const REPONSE_MAX = 400

export const cleMesReclamations = (soumissionId: number) => ["etudiant-reclamations", soumissionId] as const
export const CLE_RECLAMATIONS_RECUES = ["enseignant-reclamations"] as const

export async function deposerReclamation(soumissionId: number, questionId: number, motif: string) {
  const { data } = await api.post<ReclamationApi>("/etudiant/reclamations", { soumissionId, questionId, motif })
  return data
}

export async function mesReclamations(soumissionId: number) {
  const { data } = await api.get<ReclamationApi[]>("/etudiant/reclamations", { params: { soumissionId } })
  return data
}

export async function reclamationsRecues() {
  const { data } = await api.get<ReclamationApi[]>("/enseignant/reclamations")
  return data
}

export async function accepterReclamation(id: number, note: number, reponse?: string) {
  const { data } = await api.put<ReclamationApi>(`/enseignant/reclamations/${id}/accepter`,
    { note, ...(reponse?.trim() ? { reponse: reponse.trim() } : {}) })
  return data
}

export async function rejeterReclamation(id: number, reponse: string) {
  const { data } = await api.put<ReclamationApi>(`/enseignant/reclamations/${id}/rejeter`, { reponse: reponse.trim() })
  return data
}
