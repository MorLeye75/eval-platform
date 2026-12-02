import AxeBuilder from "@axe-core/playwright"
import { expect, test, type Page } from "@playwright/test"
import { PARTIEL, RESEAUX, connecter, copieEtudiant, evaluationEnseignant } from "./outils"

/**
 * V2.1 — Audit d'accessibilité automatique (axe-core, règles WCAG 2.1 niveaux A et AA) des écrans de chaque espace,
 * sur ordinateur et sur téléphone. Un écran qui enfreint une règle fait échouer le test, avec la règle, l'élément
 * fautif et le lien vers l'explication. Ce que l'audit ne voit pas (sens du contenu, ordre de lecture, usage réel au
 * lecteur d'écran) reste à vérifier à la main.
 */
const REGLES = ["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"]

async function auditer(page: Page, chemins: string[]) {
  const problemes: string[] = []
  for (const chemin of chemins) {
    await page.goto(chemin)
    await page.waitForLoadState("networkidle")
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
      problemes.push(`${chemin} : ${v.id} (${v.impact}) ${v.help} — ${details} — ${v.helpUrl}`)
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

    test("espace enseignant", async ({ page, request }) => {
      const reseaux = await evaluationEnseignant(request, RESEAUX)
      await connecter(page, "prof@ept.sn", "prof123")
      await auditer(page, ["/enseignant", "/enseignant/evaluations", "/enseignant/evaluations/creation",
        "/enseignant/evaluations/creation/questions", "/enseignant/validation-ia", "/enseignant/reclamations",
        `/enseignant/statistiques/${reseaux}`, `/enseignant/evaluations/${reseaux}/integrite`, "/enseignant/publication",
        "/enseignant/export", "/enseignant/notifications"])
    })

    test("espace administrateur", async ({ page }) => {
      await connecter(page, "admin@ept.sn", "admin123")
      await auditer(page, ["/admin", "/admin/comptes", "/admin/supervision", "/admin/statistiques", "/admin/parametres"])
    })
  })
}
