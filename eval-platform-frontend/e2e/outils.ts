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

/** Une copie remise d'une évaluation de l'enseignant de démonstration (pour ouvrir la copie vue par l'enseignant). */
export async function copieDeLEvaluation(request: APIRequestContext, titre: string) {
  const evaluationId = await evaluationEnseignant(request, titre)
  const entetes = await jeton(request, "prof@ept.sn", "prof123")
  const integrite: { copies: { soumissionId: number }[] } =
    await (await request.get(`${API}/enseignant/evaluations/${evaluationId}/integrite`, { headers: entetes })).json()
  expect(integrite.copies.length, `copies remises de « ${titre} »`).toBeGreaterThan(0)
  return integrite.copies[0].soumissionId
}

/**
 * Revue : l'éditeur de questions renvoie à l'étape 1 sans brouillon. On en pose un (étape 1 complète, une question de
 * chaque type) dans le stockage de l'onglet, comme l'assistant le fait, avant d'ouvrir l'éditeur.
 */
export async function poserBrouillon(page: Page) {
  await page.evaluate(() => sessionStorage.setItem("brouillon-evaluation", JSON.stringify({
    evaluationId: null,
    infos: { titre: "Audit", description: "Brouillon de test", duree: 60, dateOuverture: "2030-01-10T08:00",
      dateFermeture: "2030-01-10T18:00", statut: "BROUILLON", promotionIds: [1] },
    questions: [
      { localId: 1, type: "QCM", enonce: "Pile ?", points: 2, estChoixMultiple: false,
        choix: [{ id: 1, texte: "LIFO", estCorrect: true }, { id: 2, texte: "FIFO", estCorrect: false }] },
      { localId: 2, type: "OUVERTE", enonce: "Expliquez TCP", points: 4, grilleCorrection: "2 pts : connexion." },
      { localId: 3, type: "CODE", enonce: "Somme", points: 4, casTests: [{ id: 3, entree: "1 2", sortieAttendue: "3", estMasque: false }] },
    ],
  })))
}

/**
 * Étudiant neuf de la promotion des évaluations de démonstration, créé par l'administrateur via l'API : le compte de
 * démonstration a déjà remis ses épreuves quand d'autres fichiers passent avant.
 */
export async function nouvelEtudiant(request: APIRequestContext) {
  const admin = await jeton(request, "admin@ept.sn", "admin123")
  const promotions: { id: number; nom: string }[] = await (await request.get(`${API}/promotions`, { headers: admin })).json()
  const promotion = promotions.find((p) => p.nom === "DIC2 Informatique")!
  const email = `e2e-${Date.now()}-${Math.floor(Math.random() * 1000)}@ept.sn`
  const creation = await request.post(`${API}/admin/utilisateurs`, {
    headers: admin,
    data: { nom: "Sarr", prenom: "Fatou", email, role: "ETUDIANT", promotionId: promotion.id, numEtudiant: `M-${Date.now()}` },
  })
  expect(creation.status()).toBe(201)
  const provisoire: string = (await creation.json()).motDePasseProvisoire
  // Mot de passe provisoire : à remplacer avant tout autre usage (DS-16)
  const motDePasse = "MotDePasseE2e1"
  const changement = await request.put(`${API}/profil/mot-de-passe`, {
    headers: await jeton(request, email, provisoire),
    data: { motDePasseActuel: provisoire, nouveauMotDePasse: motDePasse },
  })
  expect(changement.ok()).toBe(true)
  return { email, motDePasse }
}

/** Ouvre l'écran d'épreuve d'une évaluation de démonstration ouverte, pour un étudiant connecté. */
export async function ouvrirEpreuve(page: Page, titre = "Structures de données — QCM") {
  await page.goto("/etudiant/evaluations")
  const carte = page.locator('[data-slot="card"]').filter({ hasText: titre })
  await carte.getByRole("link", { name: /Démarrer|Reprendre/ }).click()
  await page.getByRole("button", { name: /Démarrer l'évaluation|Reprendre l'évaluation/ }).click()
  await expect(page).toHaveURL(/\/epreuve/)
}

/** Évaluations publiées par le jeu de démonstration (DonneesDemoInitializer). */
export const RESEAUX = "Réseaux — QCM de mi-semestre"
export const PARTIEL = "Bases de données — Partiel"
