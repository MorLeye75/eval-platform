import { expect, test, type APIRequestContext, type Page } from "@playwright/test"
import { PARTIEL, RESEAUX, copieDeLEvaluation, copieEtudiant, evaluationEnseignant, poserBrouillon } from "./outils"

/**
 * Affichage sur téléphone : aucune page ne doit être plus large que l'écran. Sinon le navigateur mobile affiche toute
 * la page en version bureau rétrécie, illisible. Les tableaux larges défilent dans leur cadre, pas la page.
 */
const LARGEUR_TELEPHONE = 390

test.use({ viewport: { width: LARGEUR_TELEPHONE, height: 844 }, isMobile: true, hasTouch: true })

async function connecter(page: Page, email: string, motDePasse: string) {
  await page.goto("/login")
  await page.getByLabel("Email").fill(email)
  await page.getByLabel("Mot de passe").fill(motDePasse)
  await page.getByRole("button", { name: "Se connecter" }).click()
  await expect(page).not.toHaveURL(/\/login/)
}

/** Largeur réelle du document, une fois les données chargées. */
async function largeurDocument(page: Page) {
  await page.waitForLoadState("networkidle")
  await page.waitForTimeout(300)
  return page.evaluate(() => document.documentElement.scrollWidth)
}

async function verifierPages(page: Page, chemins: string[]) {
  const debordements: string[] = []
  for (const chemin of chemins) {
    await page.goto(chemin)
    const largeur = await largeurDocument(page)
    if (largeur > LARGEUR_TELEPHONE) debordements.push(`${chemin} (${largeur}px)`)
  }
  expect(debordements, "pages plus larges que l'écran du téléphone").toEqual([])
}

test("étudiant : accueil, évaluations, résultats, notifications et profil tiennent dans l'écran", async ({ page, request }) => {
  const copie = await copieEtudiant(request, PARTIEL)
  await connecter(page, "etudiant@ept.sn", "etudiant123")
  await verifierPages(page, ["/etudiant/dashboard", "/etudiant/evaluations", "/etudiant/notifications",
    "/etudiant/profil", "/etudiant/performances", `/etudiant/resultats/${copie}`])
  // V2.1 : le formulaire de réclamation ouvert tient aussi dans l'écran
  await page.getByRole("button", { name: /Réclamer sur cette question/ }).first().click()
  expect(await largeurDocument(page)).toBeLessThanOrEqual(LARGEUR_TELEPHONE)
})

/** Backend des tests de bout en bout (même port que playwright.config.ts). */
const API = "http://localhost:18082/api"

/**
 * Étudiant neuf de la promotion des évaluations de démonstration, créé par l'administrateur via l'API : le compte de
 * démonstration a déjà remis ses épreuves quand parcours-etudiant passe avant ce fichier.
 */
async function nouvelEtudiant(request: APIRequestContext) {
  const jeton = async (email: string, motDePasse: string) =>
    (await (await request.post(`${API}/auth/login`, { data: { email, motDePasse } })).json()).token as string
  const admin = { Authorization: `Bearer ${await jeton("admin@ept.sn", "admin123")}` }
  const promotions: { id: number; nom: string }[] = await (await request.get(`${API}/promotions`, { headers: admin })).json()
  const promotion = promotions.find((p) => p.nom === "DIC2 Informatique")!
  const email = `mobile-${Date.now()}@ept.sn`
  const creation = await request.post(`${API}/admin/utilisateurs`, {
    headers: admin,
    data: { nom: "Sarr", prenom: "Fatou", email, role: "ETUDIANT", promotionId: promotion.id, numEtudiant: `M-${Date.now()}` },
  })
  expect(creation.status()).toBe(201)
  const provisoire: string = (await creation.json()).motDePasseProvisoire
  // Mot de passe provisoire : à remplacer avant tout autre usage (DS-16)
  const motDePasse = "MotDePasseMobile1"
  const changement = await request.put(`${API}/profil/mot-de-passe`, {
    headers: { Authorization: `Bearer ${await jeton(email, provisoire)}` },
    data: { motDePasseActuel: provisoire, nouveauMotDePasse: motDePasse },
  })
  expect(changement.ok()).toBe(true)
  return { email, motDePasse }
}

test("étudiant : l'écran d'épreuve tient dans l'écran", async ({ page, request }) => {
  const etudiant = await nouvelEtudiant(request)
  await connecter(page, etudiant.email, etudiant.motDePasse)
  await page.goto("/etudiant/evaluations")
  const carte = page.locator('[data-slot="card"]').filter({ hasText: "Structures de données — QCM" })
  await carte.getByRole("link", { name: /Démarrer|Reprendre/ }).click()
  await page.getByRole("button", { name: /Démarrer l'évaluation|Reprendre l'évaluation/ }).click()
  await expect(page).toHaveURL(/\/epreuve/)
  expect(await largeurDocument(page)).toBeLessThanOrEqual(LARGEUR_TELEPHONE)
})

test("enseignant : toutes les pages de l'espace tiennent dans l'écran", async ({ page, request }) => {
  const reseaux = await evaluationEnseignant(request, RESEAUX)
  const copie = await copieDeLEvaluation(request, RESEAUX)
  await connecter(page, "prof@ept.sn", "prof123")
  // Revue : sans brouillon, l'éditeur de questions renvoyait à l'étape 1 (testée deux fois, l'éditeur jamais)
  await poserBrouillon(page)
  await verifierPages(page, ["/enseignant", "/enseignant/evaluations", "/enseignant/evaluations/creation",
    "/enseignant/evaluations/creation/questions", `/enseignant/copies/${copie}`, "/enseignant/statistiques", "/enseignant/supervision",
    "/enseignant/validation-ia", "/enseignant/publication", "/enseignant/export", "/enseignant/notifications",
    "/enseignant/reclamations", `/enseignant/evaluations/${reseaux}/integrite`])
})

test("administrateur : toutes les pages de l'espace tiennent dans l'écran", async ({ page }) => {
  await connecter(page, "admin@ept.sn", "admin123")
  await verifierPages(page, ["/admin", "/admin/comptes", "/admin/supervision", "/admin/statistiques",
    "/admin/parametres"])
})

test("Mes évaluations sur téléphone : une carte par évaluation, avec ses actions, pas de tableau", async ({ page }) => {
  await connecter(page, "prof@ept.sn", "prof123")
  await page.goto("/enseignant/evaluations")
  const evaluation = page.getByRole("article", { name: "Structures de données — QCM" })
  await expect(evaluation).toBeVisible()
  await expect(evaluation.getByRole("link", { name: /Statistiques|Supervision/ }).first()).toBeVisible()
  await expect(page.getByRole("table")).toHaveCount(0)
})

test("Gestion des comptes sur téléphone : une carte par compte, avec ses actions, pas de tableau", async ({ page }) => {
  await connecter(page, "admin@ept.sn", "admin123")
  await page.goto("/admin/comptes")
  await expect(page.getByRole("article").first()).toBeVisible()
  await expect(page.getByRole("button", { name: /^Modifier :/ }).first()).toBeVisible()
  await expect(page.getByRole("table")).toHaveCount(0)
})

/** Menu latéral sur téléphone : il s'ouvre par le bouton en haut à gauche et se replie dès qu'on choisit une page. */
for (const [espace, email, motDePasse, lien, url] of [
  ["étudiant", "etudiant@ept.sn", "etudiant123", "Mes évaluations", /\/etudiant\/evaluations$/],
  ["enseignant", "prof@ept.sn", "prof123", "Mes évaluations", /\/enseignant\/evaluations$/],
  ["administrateur", "admin@ept.sn", "admin123", "Gestion des comptes", /\/admin\/comptes$/],
] as const) {
  test(`menu latéral (${espace}) sur téléphone : il se replie après le choix d'une page`, async ({ page }) => {
    await connecter(page, email, motDePasse)
    await page.getByRole("button", { name: "Toggle Sidebar" }).first().click()
    const menu = page.getByRole("dialog")
    await expect(menu).toBeVisible()

    await menu.getByRole("link", { name: lien }).click()

    await expect(page).toHaveURL(url)
    await expect(page.getByRole("dialog")).toHaveCount(0)
  })
}
