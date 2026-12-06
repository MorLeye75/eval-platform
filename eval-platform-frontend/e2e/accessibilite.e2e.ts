import AxeBuilder from "@axe-core/playwright"
import { expect, test, type Page } from "@playwright/test"
import {
  PARTIEL, RESEAUX, connecter, copieDeLEvaluation, copieEtudiant, evaluationEnseignant, nouvelEtudiant, ouvrirEpreuve,
  poserBrouillon,
} from "./outils"

/**
 * V2.1 — Audit d'accessibilité automatique (axe-core, règles WCAG 2.1 niveaux A et AA) des écrans de chaque espace,
 * sur ordinateur et sur téléphone. Un écran qui enfreint une règle fait échouer le test, avec la règle, l'élément
 * fautif et le lien vers l'explication. Ce que l'audit ne voit pas (sens du contenu, ordre de lecture, usage réel au
 * lecteur d'écran) reste à vérifier à la main.
 */
const REGLES = ["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"]
/** Épreuve de code ouverte du jeu de démonstration (même titre que parcours-etudiant.e2e.ts). */
const EPREUVE_CODE = "Algorithmique — Exercice de code"

async function auditer(page: Page, chemins: (string | null)[]) {
  const problemes: string[] = []
  for (const chemin of chemins) {
    // null : la page déjà ouverte (écran d'épreuve, atteint par le parcours de l'étudiant)
    if (chemin !== null) await page.goto(chemin)
    await page.waitForLoadState("networkidle")
    // Revue : la page auditée est bien celle demandée (une redirection silencieuse auditait une autre page)
    if (chemin !== null) expect(new URL(page.url()).pathname, `page ouverte pour ${chemin}`).toBe(chemin)
    await page.waitForTimeout(300)
    const resultat = await new AxeBuilder({ page })
      .withTags(REGLES)
      // L'éditeur de code (Monaco) est un composant tiers : son accessibilité relève de son éditeur
      .exclude(".monaco-editor")
      .analyze()
    for (const v of resultat.violations) {
      // Élément fautif et diagnostic d'axe (pour un contraste : couleurs et ratio mesurés)
      const details = v.nodes.slice(0, 3)
        .map((n) => `${n.target.join(" ")} [${(n.failureSummary ?? "").replace(/\s+/g, " ").slice(0, 220)}] « ${n.html.slice(0, 120)} »`)
        .join(" | ")
      problemes.push(`${chemin ?? page.url()} : ${v.id} (${v.impact}) ${v.help} — ${details} — ${v.helpUrl}`)
    }
  }
  expect(problemes, "règles d'accessibilité enfreintes").toEqual([])
}

for (const [appareil, options] of [
  ["ordinateur", { viewport: { width: 1280, height: 800 } }],
  ["téléphone", { viewport: { width: 390, height: 844 }, isMobile: true, hasTouch: true }],
] as const) {
  test.describe(`accessibilité (${appareil})`, () => {
    test.use(options)

    test("page de connexion", async ({ page }) => {
      await auditer(page, ["/login"])
    })

    test("espace étudiant", async ({ page, request }) => {
      const copie = await copieEtudiant(request, PARTIEL)
      await connecter(page, "etudiant@ept.sn", "etudiant123")
      await auditer(page, ["/etudiant/dashboard", "/etudiant/evaluations", `/etudiant/resultats/${copie}`,
        "/etudiant/performances", "/etudiant/notifications", "/etudiant/profil"])
    })

    test("écran d'épreuve de l'étudiant", async ({ page, request }) => {
      const etudiant = await nouvelEtudiant(request)
      await connecter(page, etudiant.email, etudiant.motDePasse)
      await ouvrirEpreuve(page)
      await auditer(page, [null])
      // Épreuve de code : éditeur (composant tiers, exclu) et choix du langage
      await ouvrirEpreuve(page, EPREUVE_CODE)
      await page.locator(".monaco-editor").first().waitFor({ timeout: 30_000 })
      await auditer(page, [null])
    })

    test("espace enseignant", async ({ page, request }) => {
      const reseaux = await evaluationEnseignant(request, RESEAUX)
      const copie = await copieDeLEvaluation(request, RESEAUX)
      await connecter(page, "prof@ept.sn", "prof123")
      // Revue : l'éditeur de questions n'est atteint qu'avec un brouillon (sinon il renvoie à l'étape 1)
      await poserBrouillon(page)
      await auditer(page, ["/enseignant", "/enseignant/evaluations", "/enseignant/evaluations/creation",
        "/enseignant/evaluations/creation/questions", `/enseignant/copies/${copie}`, "/enseignant/validation-ia", "/enseignant/reclamations",
        `/enseignant/statistiques/${reseaux}`, `/enseignant/evaluations/${reseaux}/integrite`, "/enseignant/publication",
        "/enseignant/export", "/enseignant/notifications"])
    })

    test("espace administrateur", async ({ page }) => {
      await connecter(page, "admin@ept.sn", "admin123")
      await auditer(page, ["/admin", "/admin/comptes", "/admin/supervision", "/admin/statistiques", "/admin/parametres"])
    })
  })
}
