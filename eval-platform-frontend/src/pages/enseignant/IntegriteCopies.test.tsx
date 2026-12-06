// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, within } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { lireIntegrite, lireSimilarites, type IntegriteApi, type SimilaritesApi } from "@/lib/integrite"
import IntegriteCopies from "./IntegriteCopies"

vi.mock("@/lib/integrite", async (original) => ({
  ...(await original<typeof import("@/lib/integrite")>()),
  lireIntegrite: vi.fn(),
  lireSimilarites: vi.fn(),
}))

const INTEGRITE: IntegriteApi = {
  evaluationId: 7,
  copies: [
    {
      soumissionId: 11, etudiant: "Awa Ndiaye", niveau: "A_EXAMINER", points: 3,
      motifs: [{ date: null, categorie: "SIMILARITE", description: "Code de la question 1 identique à 96 %. Copie comparée : Ali Ba.", poids: 3, autreCopie: 12 }],
    },
    {
      soumissionId: 13, etudiant: "Moussa Diop", niveau: "A_REGARDER", points: 1,
      motifs: [{ date: "2030-01-10T09:42:00", categorie: "COLLAGE_EXTERNE", description: "Collage de 400 caractères venus de l'extérieur de l'épreuve (question 2).", poids: 1, autreCopie: null }],
    },
    { soumissionId: 14, etudiant: "Fatou Sow", niveau: "RIEN_A_SIGNALER", points: 0, motifs: [] },
  ],
}

const SIMILARITES: SimilaritesApi = {
  evaluationId: 7, copiesComparees: 3,
  paires: [{
    copieA: 11, etudiantA: "Awa Ndiaye", copieB: 12, etudiantB: "Ali Ba", nature: "CODE", questionId: 5, numeroQuestion: 1,
    score: 0.96, niveau: "FORTE", explication: "Code de la question 1 identique à 96 % (noms de variables, commentaires et mise en page ignorés).",
  }],
}

function afficher() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={["/enseignant/evaluations/7/integrite"]}>
        <Routes><Route path="/enseignant/evaluations/:id/integrite" element={<IntegriteCopies />} /></Routes>
      </MemoryRouter>
    </QueryClientProvider>
  )
}

describe("V2.1 — intégrité des copies (comparaison et indice expliqué)", () => {
  beforeEach(() => {
    vi.mocked(lireIntegrite).mockResolvedValue(INTEGRITE)
    vi.mocked(lireSimilarites).mockResolvedValue(SIMILARITES)
  })
  afterEach(() => { cleanup(); vi.clearAllMocks() })

  it("rappelle qu'aucune sanction n'est automatique, et compte les copies par niveau", async () => {
    afficher()
    expect(await screen.findByText(/Aucune sanction n'est automatique/)).toBeTruthy()
    expect(await screen.findByText("1 à examiner · 1 à regarder · 1 sans signalement")).toBeTruthy()
  })

  it("chaque copie signalée montre ses motifs datés, leur poids, et ouvre la copie comparée", async () => {
    afficher()
    fireEvent.click(await screen.findByRole("button", { name: /Awa Ndiaye/ }))
    const carte = screen.getByRole("region", { name: "Motifs : Awa Ndiaye" })
    expect(within(carte).getByText("+3")).toBeTruthy()
    expect(within(carte).getByRole("link", { name: "Ouvrir la copie comparée" }).getAttribute("href")).toBe("/enseignant/copies/12")
    expect(within(carte).getByRole("link", { name: "Ouvrir la copie de Awa Ndiaye" }).getAttribute("href")).toBe("/enseignant/copies/11")

    fireEvent.click(screen.getByRole("button", { name: /Moussa Diop/ }))
    const autre = screen.getByRole("region", { name: "Motifs : Moussa Diop" })
    expect(within(autre).getByText(/10\/01\/2030/)).toBeTruthy()
    expect(within(autre).getByText("Collage venu de l'extérieur")).toBeTruthy()
    // Une copie sans motif ne s'ouvre pas
    expect(screen.queryByRole("button", { name: /Fatou Sow/ })).toBeNull()
  })

  it("copies qui se ressemblent : nature, part commune, explication et les deux copies à ouvrir", async () => {
    afficher()
    const section = await screen.findByRole("region", { name: "Copies qui se ressemblent" })
    expect(await within(section).findByText("96 %")).toBeTruthy()
    expect(within(section).getByText("Code")).toBeTruthy()
    expect(within(section).getByText(/Code de la question 1 identique à 96 %/)).toBeTruthy()
    expect(within(section).getByRole("link", { name: "Ouvrir la copie de Ali Ba" }).getAttribute("href")).toBe("/enseignant/copies/12")
  })

  it("sans ressemblance : le dit, avec le nombre de copies comparées", async () => {
    vi.mocked(lireSimilarites).mockResolvedValue({ evaluationId: 7, copiesComparees: 25, paires: [] })
    afficher()
    expect(await screen.findByText("Aucune ressemblance notable entre les 25 copies remises.")).toBeTruthy()
  })
})
