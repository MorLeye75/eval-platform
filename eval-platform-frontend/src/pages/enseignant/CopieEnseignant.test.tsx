// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { MemoryRouter, Route, Routes } from "react-router-dom"
import { AxiosError, type AxiosResponse } from "axios"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { lireCopie, reviserNote, type CopieEnseignantApi, type ReponseCopieApi } from "@/lib/copiesEnseignant"
import { noterReponse } from "@/lib/correctionsIA"
import { lireIntegriteCopie } from "@/lib/integrite"
import CopieEnseignant from "./CopieEnseignant"

vi.mock("@/lib/copiesEnseignant", async (original) => ({
  ...(await original<typeof import("@/lib/copiesEnseignant")>()),
  lireCopie: vi.fn(),
  reviserNote: vi.fn(),
}))
// Monaco ne tourne pas dans jsdom : l'éditeur est remplacé par ses propriétés, lisibles par les tests
const editeur: { props?: { language?: string; value?: string; options?: { readOnly?: boolean } } } = {}
vi.mock("@monaco-editor/react", () => ({
  default: (props: { language?: string; value?: string; options?: { readOnly?: boolean } }) => {
    editeur.props = props
    return <pre data-testid="monaco">{props.value}</pre>
  },
}))
vi.mock("@/lib/integrite", async (original) => ({
  ...(await original<typeof import("@/lib/integrite")>()),
  lireIntegriteCopie: vi.fn(),
}))
vi.mock("@/lib/correctionsIA", async (original) => ({
  ...(await original<typeof import("@/lib/correctionsIA")>()),
  noterReponse: vi.fn(),
}))

const code = (surcharge: Partial<ReponseCopieApi> = {}): ReponseCopieApi => ({
  reponseId: 11, ordre: 1, type: "CODE", enonce: "Afficher l'entrée", pointsMax: 4, note: 2, notee: true,
  commentaire: "Correction automatique : 1/2 cas de test réussis.", texte: null, code: "print(input().strip() )",
  langage: "python", choix: [],
  casDeTests: [
    { entree: "a", sortieAttendue: "a", sortieObtenue: "a", verdict: "REUSSI", reussi: true, masque: false, messageErreur: null },
    { entree: "b", sortieAttendue: "b", sortieObtenue: "b ", verdict: "MAUVAISE_REPONSE", reussi: false, masque: true, messageErreur: null },
  ],
  revisions: [], ...surcharge,
})

const ouverte: ReponseCopieApi = {
  reponseId: 12, ordre: 2, type: "OUVERTE", enonce: "Que garantit TCP ?", pointsMax: 2, note: 1.5, notee: true,
  commentaire: null, texte: "TCP garantit l'ordre.", code: null, langage: null, choix: [], casDeTests: [], revisions: [],
}

const copie = (surcharge: Partial<CopieEnseignantApi> = {}): CopieEnseignantApi => ({
  soumissionId: 5, evaluationId: 3, evaluation: "Algorithmique", etudiant: "Fatou Sarr", numEtudiant: "ETU-1",
  statut: "EVALUE", noteFinale: 3.5, bareme: 6, resultatsPublies: false, notesModifiables: true,
  dateRemise: "2030-01-10T10:00:00", reponses: [code(), ouverte], ...surcharge,
})

function erreurHttp(status: number, detail: string) {
  const response = { status, data: { detail }, statusText: "", headers: {}, config: {} } as unknown as AxiosResponse
  return new AxiosError("Erreur HTTP", "ERR_BAD_REQUEST", undefined, undefined, response)
}

function afficher() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={["/enseignant/copies/5"]}>
        <Routes><Route path="/enseignant/copies/:id" element={<CopieEnseignant />} /></Routes>
      </MemoryRouter>
    </QueryClientProvider>
  )
}

function afficherA(chemin: string) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[chemin]}>
        <Routes><Route path="/enseignant/copies/:id" element={<CopieEnseignant />} /></Routes>
      </MemoryRouter>
    </QueryClientProvider>
  )
}

const question = (enonce: string) => screen.getByRole("article", { name: new RegExp(enonce) })

describe("copie d'un étudiant vue par l'enseignant", () => {
  beforeEach(() => {
    vi.mocked(lireCopie).mockResolvedValue(copie())
    vi.mocked(lireIntegriteCopie).mockResolvedValue({ soumissionId: 5, etudiant: "Fatou Sarr", niveau: "RIEN_A_SIGNALER", points: 0, motifs: [] })
  })
  afterEach(() => { cleanup(); vi.clearAllMocks() })

  it("V2.1 — intégrité : une ligne quand il n'y a rien ; sinon le niveau, les motifs et le lien vers toutes les copies", async () => {
    afficher()
    expect(await screen.findByText(/Intégrité : rien à signaler/)).toBeTruthy()
    cleanup()

    vi.mocked(lireIntegriteCopie).mockResolvedValue({
      soumissionId: 5, etudiant: "Fatou Sarr", niveau: "A_EXAMINER", points: 3,
      motifs: [{ date: null, categorie: "SIMILARITE", description: "Réponse à la question 2 identique à 88 %.", poids: 3, autreCopie: 9 }],
    })
    afficher()
    const panneau = await screen.findByRole("region", { name: "Intégrité de la copie" })
    expect(within(panneau).getByText("À examiner")).toBeTruthy()
    expect(within(panneau).getByText(/identique à 88 %/)).toBeTruthy()
    expect(within(panneau).getByRole("link", { name: "Ouvrir la copie comparée" }).getAttribute("href")).toBe("/enseignant/copies/9")
    expect(within(panneau).getByRole("link", { name: "Toutes les copies de l'évaluation" }).getAttribute("href"))
      .toBe("/enseignant/evaluations/3/integrite")
  })

  it("affiche l'étudiant, la note finale, le code complet et le verdict de chaque cas de test (cas masqués compris)", async () => {
    afficher()
    expect(await screen.findByRole("heading", { name: /Fatou Sarr/ })).toBeTruthy()
    expect(screen.getByText(/3,5 \/ 6/)).toBeTruthy()
    const q = question("Afficher l'entrée")
    expect(within(q).getByText("print(input().strip() )")).toBeTruthy()
    expect(within(q).getByText("Mauvaise réponse")).toBeTruthy()
    expect(within(q).getByText(/masqué/i)).toBeTruthy()
    expect(within(q).getByText("2 / 4")).toBeTruthy()
    expect(within(question("Que garantit TCP")).getByText("TCP garantit l'ordre.")).toBeTruthy()
    expect(lireCopie).toHaveBeenCalledWith(5)
  })

  it("le code s'affiche dans Monaco, coloré selon son langage, en lecture seule", async () => {
    afficher()
    const q = await screen.findByRole("article", { name: /Afficher l'entrée/ })
    expect(within(q).getByTestId("monaco").textContent).toBe("print(input().strip() )")
    expect(editeur.props?.language).toBe("python")
    expect(editeur.props?.options?.readOnly).toBe(true)
  })

  it("réviser : le motif est obligatoire, puis la nouvelle note et le motif partent au serveur", async () => {
    vi.mocked(reviserNote).mockResolvedValue({ reponseId: 11, ancienneNote: 2, nouvelleNote: 4, noteFinale: 5.5 })
    afficher()
    const q = await screen.findByRole("article", { name: /Afficher l'entrée/ })
    fireEvent.click(within(q).getByRole("button", { name: /Réviser la note/ }))
    fireEvent.change(within(q).getByLabelText("Nouvelle note"), { target: { value: "4" } })
    fireEvent.click(within(q).getByRole("button", { name: "Enregistrer la révision" }))
    expect(await within(q).findByText(/Le motif est obligatoire/)).toBeTruthy()
    expect(reviserNote).not.toHaveBeenCalled()

    fireEvent.change(within(q).getByLabelText("Motif (montré à l'étudiant)"), { target: { value: "Seul un espace final diffère." } })
    fireEvent.click(within(q).getByRole("button", { name: "Enregistrer la révision" }))
    await waitFor(() => expect(reviserNote).toHaveBeenCalledWith(11, 4, "Seul un espace final diffère."))
  })

  it("revue : adresse sans identifiant valide : message, aucune requête au serveur", async () => {
    afficherA("/enseignant/copies/abc")
    expect(await screen.findByText("Adresse de copie invalide.")).toBeTruthy()
    expect(lireCopie).not.toHaveBeenCalled()
  })

  it("revue : QCM à barème négatif : une note jusqu'à moins la pénalité est acceptée, pas en dessous", async () => {
    vi.mocked(lireCopie).mockResolvedValue(copie({ reponses: [{
      reponseId: 13, ordre: 1, type: "QCM", enonce: "Protocole fiable ?", pointsMax: 2, noteMin: -0.5, note: 2, notee: true,
      commentaire: null, texte: null, code: null, langage: null, choix: [], casDeTests: [], revisions: [],
    }] }))
    vi.mocked(reviserNote).mockResolvedValue({ reponseId: 13, ancienneNote: 2, nouvelleNote: -0.5, noteFinale: 0 })
    afficher()
    const q = await screen.findByRole("article", { name: /Protocole fiable/ })
    fireEvent.click(within(q).getByRole("button", { name: /Réviser la note/ }))
    fireEvent.change(within(q).getByLabelText("Motif (montré à l'étudiant)"), { target: { value: "Réponse fausse." } })
    fireEvent.change(within(q).getByLabelText("Nouvelle note"), { target: { value: "-1" } })
    fireEvent.click(within(q).getByRole("button", { name: "Enregistrer la révision" }))
    expect(await within(q).findByText(/entre -0,5 et 2/)).toBeTruthy()
    fireEvent.change(within(q).getByLabelText("Nouvelle note"), { target: { value: "-0.5" } })
    fireEvent.click(within(q).getByRole("button", { name: "Enregistrer la révision" }))
    await waitFor(() => expect(reviserNote).toHaveBeenCalledWith(13, -0.5, "Réponse fausse."))
  })

  it("une note hors barème est refusée avant l'envoi", async () => {
    afficher()
    const q = await screen.findByRole("article", { name: /Afficher l'entrée/ })
    fireEvent.click(within(q).getByRole("button", { name: /Réviser la note/ }))
    fireEvent.change(within(q).getByLabelText("Nouvelle note"), { target: { value: "9" } })
    fireEvent.change(within(q).getByLabelText("Motif (montré à l'étudiant)"), { target: { value: "Trop" } })
    fireEvent.click(within(q).getByRole("button", { name: "Enregistrer la révision" }))
    expect(await within(q).findByText(/entre 0 et 4/)).toBeTruthy()
    expect(reviserNote).not.toHaveBeenCalled()
  })

  it("l'historique des révisions est affiché : ancienne note, nouvelle note, motif, auteur", async () => {
    vi.mocked(lireCopie).mockResolvedValue(copie({
      reponses: [code({ note: 4, revisions: [{ ancienneNote: 2, nouvelleNote: 4, motif: "Espace final", auteur: "Moussa Ndiaye", reviseeLe: "2030-01-11T09:30:00" }] })],
    }))
    afficher()
    const q = await screen.findByRole("article", { name: /Afficher l'entrée/ })
    const historique = within(q).getByRole("list", { name: "Historique des révisions" })
    expect(within(historique).getByText(/2 → 4/)).toBeTruthy()
    expect(within(historique).getByText(/Espace final/)).toBeTruthy()
    expect(within(historique).getByText(/Moussa Ndiaye/)).toBeTruthy()
  })

  it("V2 — résultats publiés : la révision reste possible, et l'enseignant sait que l'étudiant sera prévenu", async () => {
    vi.mocked(lireCopie).mockResolvedValue(copie({ resultatsPublies: true, notesModifiables: true }))
    afficher()
    expect(await screen.findByText(/Les résultats sont publiés : une note revue est notifiée à l'étudiant/)).toBeTruthy()
    expect(screen.getAllByRole("button", { name: /Réviser la note/ }).length).toBeGreaterThan(0)
  })

  it("copie pas encore corrigée : aucun bouton de révision", async () => {
    vi.mocked(lireCopie).mockResolvedValue(copie({ notesModifiables: false }))
    afficher()
    await screen.findByRole("article", { name: /Afficher l'entrée/ })
    expect(screen.queryByRole("button", { name: /Réviser la note/ })).toBeNull()
  })

  it("code en repli manuel (non noté) : il se note ici, sans motif", async () => {
    vi.mocked(lireCopie).mockResolvedValue(copie({ statut: "EN_CORRECTION", noteFinale: null,
      reponses: [code({ note: null, notee: false, casDeTests: [], commentaire: null }), ouverte] }))
    vi.mocked(noterReponse).mockResolvedValue({ reponseId: 11, noteRetenue: 3, copieEvaluee: true, noteFinale: 4.5 })
    afficher()
    const q = await screen.findByRole("article", { name: /Afficher l'entrée/ })
    expect(within(q).getByText("À noter")).toBeTruthy()
    expect(within(q).queryByRole("button", { name: /Réviser la note/ })).toBeNull()
    fireEvent.change(within(q).getByLabelText("Note"), { target: { value: "3" } })
    fireEvent.click(within(q).getByRole("button", { name: "Enregistrer la note" }))
    await waitFor(() => expect(noterReponse).toHaveBeenCalledWith(11, 3))
  })

  it("question sans réponse (quiz laissé vide) : « Sans réponse », ni « À noter » ni formulaire", async () => {
    vi.mocked(lireCopie).mockResolvedValue(copie({ noteFinale: 0, reponses: [
      { ...ouverte, reponseId: null, type: "QUIZ_CHRONOMETREE", enonce: "Quelle clause filtre les groupes ?", note: null, notee: false, texte: null },
    ] }))
    afficher()
    const q = await screen.findByRole("article", { name: /Quelle clause filtre les groupes/ })
    expect(within(q).getByText("Sans réponse")).toBeTruthy()
    expect(within(q).queryByText("À noter")).toBeNull()
    expect(within(q).queryByRole("button")).toBeNull()
  })

  it("refus du serveur (409, résultats publiés entre-temps) : son message est affiché", async () => {
    vi.mocked(reviserNote).mockRejectedValue(erreurHttp(409, "Les résultats sont publiés : les notes de cette évaluation ne sont plus modifiables."))
    afficher()
    const q = await screen.findByRole("article", { name: /Afficher l'entrée/ })
    fireEvent.click(within(q).getByRole("button", { name: /Réviser la note/ }))
    fireEvent.change(within(q).getByLabelText("Nouvelle note"), { target: { value: "3" } })
    fireEvent.change(within(q).getByLabelText("Motif (montré à l'étudiant)"), { target: { value: "Relecture" } })
    fireEvent.click(within(q).getByRole("button", { name: "Enregistrer la révision" }))
    expect(await within(q).findByText(/ne sont plus modifiables/)).toBeTruthy()
  })
})
