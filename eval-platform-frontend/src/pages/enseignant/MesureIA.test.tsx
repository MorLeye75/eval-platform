// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { afterEach, describe, expect, it, vi } from "vitest"
import { mesurerIA, type MesureIAApi } from "@/lib/correctionsIA"
import MesureIA from "./MesureIA"

vi.mock("@/lib/correctionsIA", async (original) => ({
  ...(await original<typeof import("@/lib/correctionsIA")>()),
  mesurerIA: vi.fn(),
}))

const VIDE: MesureIAApi = {
  decidees: 0, enAttente: 3, accepteesTelles: 0, notesChangees: 0, rejetees: 0,
  tauxAcceptation: null, ecartMoyen: null, biais: null, ecartsImportants: 0, questions: [],
}

const MESUREE: MesureIAApi = {
  decidees: 8, enAttente: 0, accepteesTelles: 6, notesChangees: 2, rejetees: 1,
  tauxAcceptation: 0.75, ecartMoyen: 0.38, biais: 0.31, ecartsImportants: 1,
  questions: [
    { questionId: 1, evaluationId: 7, evaluation: "Réseaux", enonce: "Expliquez TCP", pointsMax: 4, decidees: 4, ecartMoyen: 0, biais: 0 },
    { questionId: 2, evaluationId: 7, evaluation: "Réseaux", enonce: "Comparez TCP et UDP", pointsMax: 4, decidees: 4, ecartMoyen: 1.25, biais: 1.25 },
  ],
}

function afficher() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  render(<QueryClientProvider client={client}><MesureIA evaluations={[{ id: 7, titre: "Réseaux" }]} /></QueryClientProvider>)
}

describe("V2.1 — mesure de l'IA", () => {
  afterEach(() => { cleanup(); vi.clearAllMocks() })

  it("sans décision : explique que la mesure viendra après les premières validations", async () => {
    vi.mocked(mesurerIA).mockResolvedValue(VIDE)
    afficher()
    expect(await screen.findByText(/Pas encore de proposition décidée/)).toBeTruthy()
    expect(screen.queryByText(/acceptées telles quelles/i)).toBeNull()
  })

  it("indicateurs lisibles : part acceptée, écart moyen, tendance, et question à revoir (grille conseillée)", async () => {
    vi.mocked(mesurerIA).mockResolvedValue(MESUREE)
    afficher()
    expect(await screen.findByText("75 %")).toBeTruthy()
    expect(screen.getByText("6 sur 8 acceptées telles quelles")).toBeTruthy()
    expect(screen.getByText("0,38 pt")).toBeTruthy()
    expect(screen.getByText(/L'IA note plus haut que vous de 0,31 pt en moyenne/)).toBeTruthy()
    // Question 2 : écart de 1,25 sur 4 (plus du quart du barème) → à revoir
    const aRevoir = screen.getAllByText(/préciser la grille de correction/)
    expect(aRevoir).toHaveLength(1)
    expect(screen.getByText("Comparez TCP et UDP")).toBeTruthy()
  })

  it("filtre par évaluation : la mesure est relue pour l'évaluation choisie", async () => {
    vi.mocked(mesurerIA).mockResolvedValue(MESUREE)
    afficher()
    await screen.findByText("75 %")
    expect(vi.mocked(mesurerIA)).toHaveBeenLastCalledWith(undefined)
    fireEvent.change(screen.getByLabelText("Mesurer sur"), { target: { value: "7" } })
    await waitFor(() => expect(vi.mocked(mesurerIA)).toHaveBeenLastCalledWith(7))
  })
})
