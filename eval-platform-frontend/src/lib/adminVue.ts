import { api } from "@/lib/axios"
import type { NiveauAlerte } from "@/types"

// Vue d'ensemble de l'administrateur (DS-18) : trois lectures seules du serveur. Un indicateur `null` signifie « pas de
// donnée » (aucune copie notée) : l'écran affiche « — », jamais un 0 trompeur.

export interface ServiceApi { nom: string; etat: string; detail: string | null }

export interface TableauDeBordApi {
  nbUtilisateurs: number
  parRole: { etudiants: number; enseignants: number; admins: number }
  nbEvaluationsEnCours: number
  nbEvaluationsPubliees: number
  nbSoumissions7j: number
  nbAlertes7j: number
  services: ServiceApi[]
}

export interface EvaluationEnCoursApi {
  id: number
  titre: string
  enseignant: string
  nbAttendus: number
  nbCommences: number
  nbSoumis: number
  dateOuverture: string
  dateFermeture: string
}

export interface AlerteGlobaleApi {
  id: number
  evaluationId: number
  evaluation: string
  etudiant: string
  description: string
  niveau: NiveauAlerte
  date: string
}

export interface SupervisionGlobaleApi { evaluations: EvaluationEnCoursApi[]; alertes: AlerteGlobaleApi[] }

export interface StatPromotionApi {
  id: number
  nom: string
  annee: string
  effectif: number
  nbEvaluations: number
  nbCopiesNotees: number
  moyenneSur20: number | null
  tauxReussite: number | null
}

export interface StatistiquesGlobalesApi {
  nbEvaluations: number
  nbCopies: number
  nbCopiesNotees: number
  tauxRemise: number | null
  moyenneSur20: number | null
  tauxReussite: number | null
  promotions: StatPromotionApi[]
}

export const CLE_ADMIN_TABLEAU = ["admin-tableau-de-bord"] as const
export const CLE_ADMIN_SUPERVISION = ["admin-supervision"] as const
export const CLE_ADMIN_STATISTIQUES = ["admin-statistiques"] as const
/** La supervision globale est relue toutes les 30 secondes. */
export const INTERVALLE_SUPERVISION_GLOBALE_MS = 30_000

export async function tableauDeBordAdmin() {
  return (await api.get<TableauDeBordApi>("/admin/tableau-de-bord")).data
}
export async function supervisionGlobale() {
  return (await api.get<SupervisionGlobaleApi>("/admin/supervision")).data
}
export async function statistiquesGlobales() {
  return (await api.get<StatistiquesGlobalesApi>("/admin/statistiques")).data
}

/** « 13,4 / 20 » ou « — » quand l'indicateur n'existe pas. */
export function sur20(valeur: number | null) {
  return valeur === null ? "—" : `${valeur.toLocaleString("fr-FR", { maximumFractionDigits: 2 })} / 20`
}

/** « 78 % » ou « — » quand l'indicateur n'existe pas. */
export function pourcent(valeur: number | null) {
  return valeur === null ? "—" : `${valeur.toLocaleString("fr-FR", { maximumFractionDigits: 1 })} %`
}

// ---------------------------------------------------------------- configuration en vigueur (DS-18, section D)

export type SourceParametre = "CODE" | "DEPLOIEMENT" | "ADMIN"

/** Un paramètre modifiable (V2) a une clé, sa valeur brute et ses bornes ; les autres ont ces champs à null. */
export interface ParametreApi {
  libelle: string
  valeur: string
  /** Revue : les trois seules sources que le serveur envoie (le « | string » rendait l'union inutile). */
  source: SourceParametre
  modifiable?: boolean
  cle?: string | null
  nombre?: number | null
  min?: number | null
  max?: number | null
  unite?: string | null
}
export interface SectionConfigurationApi { titre: string; parametres: ParametreApi[] }

export const CLE_CONFIGURATION = ["admin-configuration"] as const
export const CLE_HISTORIQUE_PARAMETRES = ["admin-historique-parametres"] as const

/** Ce que le serveur applique réellement ; jamais de secret. */
export async function configurationSysteme() {
  const { data } = await api.get<{ sections: SectionConfigurationApi[] }>("/admin/configuration")
  return data
}

/** V2 : nouvelle valeur d'un paramètre, avec le motif (obligatoire, gardé dans l'historique). */
export async function modifierParametre(cle: string, valeur: number, motif: string) {
  const { data } = await api.put<ParametreApi>(`/admin/configuration/parametres/${cle}`, { valeur, motif })
  return data
}

export interface ChangementParametreApi {
  cle: string
  libelle: string
  ancienneValeur: number
  nouvelleValeur: number
  motif: string
  auteur: string
  modifieLe: string
}

export async function historiqueParametres(page = 0) {
  const { data } = await api.get<{ content: ChangementParametreApi[]; page: number; totalPages: number; totalElements: number }>(
    "/admin/configuration/historique", { params: { page } })
  return data
}
