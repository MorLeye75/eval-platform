// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { AxiosError, type AxiosResponse } from "axios"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import {
  accepterReclamation,
  deposerReclamation,
  mesReclamations,
  reclamationsRecues,
  rejeterReclamation,
  type ReclamationApi,
} from "@/lib/reclamations"
import { resultatsCopie } from "@/lib/resultats"
import ResultatsDetail from "./etudiant/ResultatsDetail"
import ReclamationsEnseignant from "./enseignant/ReclamationsEnseignant"
import { destination } from "@/lib/notifications"
import type { NotificationItem } from "@/types"

vi.mock("@/lib/reclamations", async (original) => ({
  ...(await original<typeof import("@/lib/reclamations")>()),
  deposerReclamation: vi.fn(),
  mesReclamations: vi.fn(),
  reclamationsRecues: vi.fn(),
  accepterReclamation: vi.fn(),
  rejeterReclamation: vi.fn(),
}))
vi.mock("@/lib/resultats", async (original) => ({
  ...(await original<typeof import("@/lib/resultats")>()),
  resultatsCopie: vi.fn(),
}))

const reclamation = (surcharge: Partial<ReclamationApi> = {}): ReclamationApi => ({
  id: 4, soumissionId: 80, evaluationId: 8, evaluation: "Réseaux", etudiant: "Awa Ndiaye", questionId: 1, numeroQuestion: 1,
  question: "Décrivez l'ouverture d'une connexion TCP.", reponse: "SYN, SYN-ACK puis ACK.", pointsMax: 4,
  motif: "J'ai bien cité les trois étapes.", statut: "EN_ATTENTE", deposeeLe: "2030-01-12T10:00:00", noteAvant: 1,
  noteApres: null, noteActuelle: 1, reponseEnseignant: null, traiteeLe: null, ...surcharge,
})

function erreurHttp(status: number, detail: string) {
  const response = { status, data: { detail }, statusText: "", headers: {}, config: {} } as unknown as AxiosResponse
  return new AxiosError("Erreur HTTP", "ERR_BAD_REQUEST", undefined, undefined, response)
}

function rendre(element: React.ReactElement, chemin: string, motif: string) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[chemin]}><Routes><Route path={motif} element={element} /></Routes></MemoryRouter>
    </QueryClientProvider>
  )
}

const RESULTATS = {
  etat: "PUBLIES", soumissionId: 80, evaluationId: 8, titre: "Réseaux", dateRemise: "2030-01-10T10:00:00",
  noteFinale: 3, totalPoints: 6, feedbackGeneral: null, moyennePromotion: null, ecartMoyenne: null, corrigeVisible: true,
  questions: [
    { questionId: 1, ordre: 1, type: "OUVERTE", enonce: "Décrivez l'ouverture d'une connexion TCP.", points: 4, noteObtenue: 1,
      commentaire: null, choix: [], texteSoumis: "SYN, SYN-ACK puis ACK.", codeSoumis: null, langage: null, casTests: [] },
    { questionId: 2, ordre: 2, type: "OUVERTE", enonce: "Citez un protocole non fiable.", points: 2, noteObtenue: 2,
      commentaire: null, choix: [], texteSoumis: "UDP", codeSoumis: null, langage: null, casTests: [] },
  ],
}

describe("V2.1 — réclamation de l'étudiant, sur une question précise", () => {
  beforeEach(() => {
    vi.mocked(resultatsCopie).mockResolvedValue(RESULTATS as never)
    vi.mocked(mesReclamations).mockResolvedValue([])
  })
  afterEach(() => { cleanup(); vi.clearAllMocks() })

  it("réclamer : motif d'au moins 10 caractères, envoyé pour cette question seulement", async () => {
    vi.mocked(deposerReclamation).mockResolvedValue(reclamation())
    rendre(<ResultatsDetail />, "/etudiant/resultats/80", "/etudiant/resultats/:id")
    const boutons = await screen.findAllByRole("button", { name: /Réclamer sur cette question/ })
    expect(boutons).toHaveLength(2)
    fireEvent.click(boutons[0])

    const motif = screen.getByLabelText("Ce qui vous semble mal noté (question 1)")
    fireEvent.change(motif, { target: { value: "Trop court" .slice(0, 6) } })
    fireEvent.click(screen.getByRole("button", { name: "Envoyer la réclamation" }))
    expect(await screen.findByText(/au moins 10 caractères/)).toBeTruthy()
    expect(deposerReclamation).not.toHaveBeenCalled()

    fireEvent.change(motif, { target: { value: "J'ai bien cité les trois étapes." } })
    fireEvent.click(screen.getByRole("button", { name: "Envoyer la réclamation" }))
    await waitFor(() => expect(deposerReclamation).toHaveBeenCalledWith(80, 1, "J'ai bien cité les trois étapes."))
  })

  it("état d'une réclamation : en attente, ou rejetée avec la réponse de l'enseignant ; plus de bouton pour cette question", async () => {
    vi.mocked(mesReclamations).mockResolvedValue([
      reclamation({ statut: "REJETEE", reponseEnseignant: "La troisième étape manque d'explication.", traiteeLe: "2030-01-13T09:00:00" }),
    ])
    rendre(<ResultatsDetail />, "/etudiant/resultats/80", "/etudiant/resultats/:id")
    expect(await screen.findByText(/Réclamation rejetée : la note est maintenue/)).toBeTruthy()
    expect(screen.getByText(/La troisième étape manque d'explication/)).toBeTruthy()
    expect(screen.getAllByRole("button", { name: /Réclamer sur cette question/ })).toHaveLength(1)
  })

  it("revue : réclamations impossibles à charger : message et « Réessayer », jamais d'échec silencieux", async () => {
    vi.mocked(mesReclamations).mockRejectedValueOnce(erreurHttp(500, "Erreur serveur")).mockResolvedValue([])
    rendre(<ResultatsDetail />, "/etudiant/resultats/80", "/etudiant/resultats/:id")
    expect(await screen.findByText(/Vos réclamations n'ont pas pu être chargées/)).toBeTruthy()
    fireEvent.click(screen.getByRole("button", { name: "Réessayer" }))
    expect((await screen.findAllByRole("button", { name: /Réclamer sur cette question/ })).length).toBe(2)
  })

  it("refus du serveur (délai dépassé) : son message est affiché", async () => {
    vi.mocked(deposerReclamation).mockRejectedValue(erreurHttp(409, "Le délai de réclamation (7 jours après la publication des résultats) est dépassé."))
    rendre(<ResultatsDetail />, "/etudiant/resultats/80", "/etudiant/resultats/:id")
    fireEvent.click((await screen.findAllByRole("button", { name: /Réclamer sur cette question/ }))[0])
    fireEvent.change(screen.getByLabelText("Ce qui vous semble mal noté (question 1)"), { target: { value: "Ma réponse est complète." } })
    fireEvent.click(screen.getByRole("button", { name: "Envoyer la réclamation" }))
    expect(await screen.findByText(/délai de réclamation/)).toBeTruthy()
  })
})

describe("V2.1 — réclamations reçues par l'enseignant", () => {
  beforeEach(() => {
    vi.mocked(reclamationsRecues).mockResolvedValue([
      reclamation(),
      reclamation({ id: 5, etudiant: "Ali Ba", statut: "ACCEPTEE", noteApres: 3, noteActuelle: 3, reponseEnseignant: "Exact." }),
    ])
  })
  afterEach(() => { cleanup(); vi.clearAllMocks() })

  it("une réclamation en attente montre la question, la réponse, la note et le motif ; accepter exige une note dans le barème", async () => {
    vi.mocked(accepterReclamation).mockResolvedValue(reclamation({ statut: "ACCEPTEE", noteApres: 3.5 }))
    rendre(<ReclamationsEnseignant />, "/enseignant/reclamations", "/enseignant/reclamations")
    const carte = await screen.findByRole("article", { name: /Awa Ndiaye/ })
    expect(within(carte).getByText("SYN, SYN-ACK puis ACK.")).toBeTruthy()
    expect(within(carte).getByText("J'ai bien cité les trois étapes.")).toBeTruthy()
    expect(within(carte).getByText(/Note actuelle : 1 \/ 4/)).toBeTruthy()
    expect(within(carte).getByRole("link", { name: "Ouvrir la copie" }).getAttribute("href")).toBe("/enseignant/copies/80")

    fireEvent.change(within(carte).getByLabelText("Nouvelle note"), { target: { value: "5" } })
    fireEvent.click(within(carte).getByRole("button", { name: "Accepter et revoir la note" }))
    expect(await within(carte).findByText(/entre 0 et 4/)).toBeTruthy()
    expect(accepterReclamation).not.toHaveBeenCalled()

    fireEvent.change(within(carte).getByLabelText("Nouvelle note"), { target: { value: "3,5" } })
    fireEvent.change(within(carte).getByLabelText("Réponse à l'étudiant"), { target: { value: "Vous avez raison." } })
    fireEvent.click(within(carte).getByRole("button", { name: "Accepter et revoir la note" }))
    await waitFor(() => expect(accepterReclamation).toHaveBeenCalledWith(4, 3.5, "Vous avez raison."))
  })

  it("revue : après une décision, la copie, les notes et les statistiques de l'évaluation sont relues", async () => {
    const invalider = vi.spyOn(QueryClient.prototype, "invalidateQueries")
    vi.mocked(accepterReclamation).mockResolvedValue(reclamation({ statut: "ACCEPTEE", noteApres: 3 }))
    rendre(<ReclamationsEnseignant />, "/enseignant/reclamations", "/enseignant/reclamations")
    const carte = await screen.findByRole("article", { name: /Awa Ndiaye/ })
    fireEvent.change(within(carte).getByLabelText("Nouvelle note"), { target: { value: "3" } })
    fireEvent.click(within(carte).getByRole("button", { name: "Accepter et revoir la note" }))
    await waitFor(() => expect(accepterReclamation).toHaveBeenCalled())
    await waitFor(() => {
      const cles = invalider.mock.calls.map(([filtre]) => JSON.stringify((filtre as { queryKey: unknown }).queryKey))
      expect(cles).toEqual(expect.arrayContaining([
        JSON.stringify(["enseignant-copie", 80]), JSON.stringify(["enseignant-resultats", "8"]),
        JSON.stringify(["enseignant-statistiques", "8"]), JSON.stringify(["enseignant-reclamations"]),
      ]))
    })
    invalider.mockRestore()
  })

  it("rejeter exige une réponse ; les réclamations traitées sont dans leur onglet", async () => {
    vi.mocked(rejeterReclamation).mockResolvedValue(reclamation({ statut: "REJETEE" }))
    rendre(<ReclamationsEnseignant />, "/enseignant/reclamations", "/enseignant/reclamations")
    const carte = await screen.findByRole("article", { name: /Awa Ndiaye/ })
    fireEvent.click(within(carte).getByRole("button", { name: "Rejeter" }))
    expect(await within(carte).findByText(/Expliquez à l'étudiant/)).toBeTruthy()
    expect(rejeterReclamation).not.toHaveBeenCalled()
    fireEvent.change(within(carte).getByLabelText("Réponse à l'étudiant"), { target: { value: "La note est juste." } })
    fireEvent.click(within(carte).getByRole("button", { name: "Rejeter" }))
    await waitFor(() => expect(rejeterReclamation).toHaveBeenCalledWith(4, "La note est juste."))

    expect(screen.queryByRole("article", { name: /Ali Ba/ })).toBeNull()
    fireEvent.click(screen.getByRole("tab", { name: /Traitées/ }))
    const traitee = await screen.findByRole("article", { name: /Ali Ba/ })
    expect(within(traitee).getByText(/Acceptée/)).toBeTruthy()
    expect(within(traitee).getByText(/1 → 3/)).toBeTruthy()
  })
})

describe("V2.1 — notifications de réclamation", () => {
  const notification = (type: NotificationItem["type"]) =>
    ({ id: 1, type, message: "m", lue: false, dateEnvoi: "2030-01-12T10:00:00", evaluationId: 8, soumissionId: 80 }) as NotificationItem

  it("l'enseignant va à ses réclamations ; l'étudiant à ses résultats", () => {
    expect(destination(notification("RECLAMATION_DEPOSEE"), "ENSEIGNANT")).toBe("/enseignant/reclamations")
    expect(destination(notification("RECLAMATION_TRAITEE"), "ETUDIANT")).toBe("/etudiant/resultats/80")
  })
})
