import { expect, type APIRequestContext, type Page } from "@playwright/test"

/** Backend des tests de bout en bout (même port que playwright.config.ts). */
export const API = "http://localhost:18082/api"

export async function connecter(page: Page, email: string, motDePasse: string) {
  await page.goto("/login")
  await page.getByLabel("Email").fill(email)
  await page.getByLabel("Mot de passe").fill(motDePasse)
  await page.getByRole("button", { name: "Se connecter" }).click()
  await expect(page).not.toHaveURL(/\/login/)
}

export async function jeton(request: APIRequestContext, email: string, motDePasse: string) {
  const reponse = await request.post(`${API}/auth/login`, { data: { email, motDePasse } })
  expect(reponse.ok()).toBe(true)
  return { Authorization: `Bearer ${(await reponse.json()).token as string}` }
}

/** Copie de l'étudiant de démonstration pour une évaluation de démonstration (résultats publiés). */
export async function copieEtudiant(request: APIRequestContext, titre: string) {
  const entetes = await jeton(request, "etudiant@ept.sn", "etudiant123")
  const evaluations: { titre: string; soumissionId: number | null }[] =
    await (await request.get(`${API}/etudiant/evaluations`, { headers: entetes })).json()
  const evaluation = evaluations.find((e) => e.titre === titre)
  expect(evaluation?.soumissionId, `copie de l'étudiant pour « ${titre} »`).toBeTruthy()
  return evaluation!.soumissionId as number
}

/** Identifiant d'une évaluation de l'enseignant de démonstration. */
export async function evaluationEnseignant(request: APIRequestContext, titre: string) {
  const entetes = await jeton(request, "prof@ept.sn", "prof123")
  const evaluations: { id: number; titre: string }[] =
    await (await request.get(`${API}/enseignant/evaluations`, { headers: entetes })).json()
  const evaluation = evaluations.find((e) => e.titre === titre)
  expect(evaluation, `évaluation « ${titre} »`).toBeTruthy()
  return evaluation!.id
}

/** Évaluations publiées par le jeu de démonstration (DonneesDemoInitializer). */
export const RESEAUX = "Réseaux — QCM de mi-semestre"
export const PARTIEL = "Bases de données — Partiel"
