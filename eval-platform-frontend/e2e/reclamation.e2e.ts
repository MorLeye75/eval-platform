import { expect, test } from "@playwright/test"
import { PARTIEL, connecter, copieEtudiant } from "./outils"

/**
 * V2.1 — Réclamation de bout en bout, sans simulation : l'étudiant réclame sur une question de son partiel publié,
 * l'enseignant la trouve dans ses réclamations et la rejette avec une réponse, l'étudiant lit cette réponse.
 */
test("réclamation : déposée par l'étudiant, rejetée avec une réponse par l'enseignant, lue par l'étudiant", async ({ browser, request }) => {
  const copie = await copieEtudiant(request, PARTIEL)
  const motif = `Ma réponse cite la clé primaire et la clé étrangère (${Date.now()}).`

  const etudiant = await browser.newPage()
  await connecter(etudiant, "etudiant@ept.sn", "etudiant123")
  await etudiant.goto(`/etudiant/resultats/${copie}`)
  await etudiant.getByRole("button", { name: /Réclamer sur cette question/ }).first().click()
  await etudiant.getByLabel(/Ce qui vous semble mal noté/).fill(motif)
  await etudiant.getByRole("button", { name: "Envoyer la réclamation" }).click()
  await expect(etudiant.getByText(/en attente de la réponse de l'enseignant/)).toBeVisible()

  const prof = await browser.newPage()
  await connecter(prof, "prof@ept.sn", "prof123")
  await prof.goto("/enseignant/reclamations")
  const carte = prof.getByRole("article").filter({ hasText: motif })
  await expect(carte).toBeVisible()
  await expect(carte.getByRole("heading")).toContainText(PARTIEL)
  await carte.getByLabel("Réponse à l'étudiant").fill("La clé étrangère n'est pas justifiée : la note est maintenue.")
  await carte.getByRole("button", { name: "Rejeter" }).click()
  await expect(prof.getByRole("article").filter({ hasText: motif })).toHaveCount(0)
  await prof.getByRole("tab", { name: /Traitées/ }).click()
  await expect(prof.getByRole("article").filter({ hasText: motif })).toContainText("Rejetée")

  await etudiant.reload()
  await expect(etudiant.getByText("Réclamation rejetée : la note est maintenue.")).toBeVisible()
  await expect(etudiant.getByText(/La clé étrangère n'est pas justifiée/)).toBeVisible()
})
