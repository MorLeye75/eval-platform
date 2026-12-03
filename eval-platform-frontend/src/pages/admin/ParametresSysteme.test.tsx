// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { AxiosError, type AxiosResponse } from "axios"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import {
  configurationSysteme, historiqueParametres, modifierParametre, type ParametreApi, type SectionConfigurationApi,
} from "@/lib/adminVue"
import ParametresSysteme from "./ParametresSysteme"

vi.mock("@/lib/adminVue", async (original) => ({
  ...(await original<typeof import("@/lib/adminVue")>()),
  configurationSysteme: vi.fn(),
  historiqueParametres: vi.fn(),
  modifierParametre: vi.fn(),
}))

const ECHECS: ParametreApi = {
  libelle: "Échecs de connexion avant blocage", valeur: "5", source: "DEPLOIEMENT", modifiable: true,
  cle: "CONNEXION_MAX_ECHECS", nombre: 5, min: 3, max: 20, unite: "",
}
const CONFIG: { sections: SectionConfigurationApi[] } = {
  sections: [
    { titre: "Passation", parametres: [{ libelle: "Marge de tolérance après la fermeture", valeur: "2 min", source: "CODE", modifiable: true,
      cle: "MARGE_TOLERANCE_MINUTES", nombre: 2, min: 0, max: 10, unite: "min" }] },
    { titre: "Sécurité des comptes", parametres: [
      { libelle: "Durée de validité d'une session", valeur: "24 h", source: "DEPLOIEMENT", modifiable: false, cle: null, nombre: null, min: null, max: null, unite: null },
      ECHECS,
    ] },
  ],
}
const HISTORIQUE_VIDE = { content: [], page: 0, totalPages: 0, totalElements: 0 }

function erreurHttp(status: number, detail: string) {
  const response = { status, data: { detail }, statusText: "", headers: {}, config: {} } as unknown as AxiosResponse
  return new AxiosError("Erreur HTTP", "ERR_BAD_REQUEST", undefined, undefined, response)
}

function afficher() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  render(<QueryClientProvider client={client}><ParametresSysteme /></QueryClientProvider>)
}

function ligne(libelle: string) {
  return screen.getByText(libelle).closest("div[data-parametre]") as HTMLElement
}

describe("paramètres système (DS-18, V2 : modifiables avec historique)", () => {
  beforeEach(() => {
    vi.mocked(configurationSysteme).mockResolvedValue(CONFIG)
    vi.mocked(historiqueParametres).mockResolvedValue(HISTORIQUE_VIDE)
  })
  afterEach(() => { cleanup(); vi.clearAllMocks() })

  it("affiche les valeurs du serveur par section, avec leur source", async () => {
    afficher()
    const passation = (await screen.findByText("Passation")).closest("div[class*='rounded-2xl']") as HTMLElement
    expect(within(passation).getByText("Marge de tolérance après la fermeture")).toBeTruthy()
    expect(within(passation).getByText("2 min")).toBeTruthy()
    expect(within(passation).getByText("Fixé dans le code")).toBeTruthy()
    expect(screen.getAllByText("Configuration du déploiement").length).toBe(2)
  })

  it("seuls les paramètres modifiables ont un bouton « Modifier » ; le reste est en lecture seule", async () => {
    afficher()
    await screen.findByText("Passation")
    expect(within(ligne("Échecs de connexion avant blocage")).getByRole("button", { name: /Modifier/ })).toBeTruthy()
    expect(within(ligne("Durée de validité d'une session")).queryByRole("button")).toBeNull()
  })

  it("modifier : nouvelle valeur et motif envoyés, configuration et historique relus", async () => {
    vi.mocked(modifierParametre).mockResolvedValue({ ...ECHECS, valeur: "3", nombre: 3, source: "ADMIN" })
    afficher()
    await screen.findByText("Passation")
    const l = ligne("Échecs de connexion avant blocage")
    fireEvent.click(within(l).getByRole("button", { name: /Modifier/ }))
    fireEvent.change(within(l).getByLabelText("Nouvelle valeur"), { target: { value: "3" } })
    fireEvent.change(within(l).getByLabelText("Motif du changement"), { target: { value: "Examen national" } })
    fireEvent.click(within(l).getByRole("button", { name: "Enregistrer" }))

    await waitFor(() => expect(modifierParametre).toHaveBeenCalledWith("CONNEXION_MAX_ECHECS", 3, "Examen national"))
    await waitFor(() => expect(configurationSysteme).toHaveBeenCalledTimes(2))
    expect(historiqueParametres).toHaveBeenCalledTimes(2)
  })

  it("contrôles avant envoi : hors bornes ou sans motif, rien n'est envoyé et la raison est dite", async () => {
    afficher()
    await screen.findByText("Passation")
    const l = ligne("Échecs de connexion avant blocage")
    fireEvent.click(within(l).getByRole("button", { name: /Modifier/ }))
    fireEvent.change(within(l).getByLabelText("Nouvelle valeur"), { target: { value: "25" } })
    fireEvent.change(within(l).getByLabelText("Motif du changement"), { target: { value: "Essai" } })
    fireEvent.click(within(l).getByRole("button", { name: "Enregistrer" }))
    expect(within(l).getByText("Valeur entre 3 et 20.")).toBeTruthy()

    fireEvent.change(within(l).getByLabelText("Nouvelle valeur"), { target: { value: "4" } })
    fireEvent.change(within(l).getByLabelText("Motif du changement"), { target: { value: "  " } })
    fireEvent.click(within(l).getByRole("button", { name: "Enregistrer" }))
    expect(within(l).getByText("Le motif est obligatoire.")).toBeTruthy()
    expect(modifierParametre).not.toHaveBeenCalled()
  })

  it("refus du serveur : son message est affiché", async () => {
    vi.mocked(modifierParametre).mockRejectedValue(erreurHttp(400, "La valeur est déjà 5."))
    afficher()
    await screen.findByText("Passation")
    const l = ligne("Échecs de connexion avant blocage")
    fireEvent.click(within(l).getByRole("button", { name: /Modifier/ }))
    fireEvent.change(within(l).getByLabelText("Nouvelle valeur"), { target: { value: "6" } })
    fireEvent.change(within(l).getByLabelText("Motif du changement"), { target: { value: "Essai" } })
    fireEvent.click(within(l).getByRole("button", { name: "Enregistrer" }))
    expect(await within(l).findByText("La valeur est déjà 5.")).toBeTruthy()
  })

  it("historique : ancienne → nouvelle valeur, motif et auteur ; message s'il est vide", async () => {
    vi.mocked(historiqueParametres).mockResolvedValue({ content: [{ cle: "CONNEXION_MAX_ECHECS", libelle: "Échecs de connexion avant blocage",
      ancienneValeur: 5, nouvelleValeur: 3, motif: "Examen national", auteur: "Admin Directeur", modifieLe: "2026-12-02T09:30:00" }],
      page: 0, totalPages: 1, totalElements: 1 })
    afficher()
    const historique = await screen.findByRole("list", { name: "Historique des changements" })
    expect(within(historique).getByText(/5 → 3/)).toBeTruthy()
    expect(within(historique).getByText(/Examen national/)).toBeTruthy()
    expect(within(historique).getByText(/Admin Directeur/)).toBeTruthy()
  })

  it("revue : historique sur plusieurs pages : « Plus anciens » et « Plus récents » lisent la page voulue", async () => {
    const ligne = (motif: string) => ({ cle: "CONNEXION_MAX_ECHECS", libelle: "Échecs de connexion avant blocage",
      ancienneValeur: 5, nouvelleValeur: 3, motif, auteur: "Admin", modifieLe: "2026-12-02T09:30:00" })
    vi.mocked(historiqueParametres).mockImplementation(async (page = 0) =>
      ({ content: [ligne(page === 0 ? "Récent" : "Ancien")], page, totalPages: 2, totalElements: 21 }))
    afficher()
    expect(await screen.findByText(/Récent/)).toBeTruthy()
    expect(screen.getByText("Page 1 sur 2")).toBeTruthy()
    expect((screen.getByRole("button", { name: "Plus récents" }) as HTMLButtonElement).disabled).toBe(true)
    fireEvent.click(screen.getByRole("button", { name: "Plus anciens" }))
    expect(await screen.findByText(/Ancien/)).toBeTruthy()
    expect(historiqueParametres).toHaveBeenLastCalledWith(1)
    expect((screen.getByRole("button", { name: "Plus anciens" }) as HTMLButtonElement).disabled).toBe(true)
  })

  it("historique vide : message clair", async () => {
    afficher()
    expect(await screen.findByText("Aucun changement pour l'instant.")).toBeTruthy()
  })

  it("chargement impossible : message et nouvel essai", async () => {
    vi.mocked(configurationSysteme).mockRejectedValueOnce(new Error("réseau")).mockResolvedValue(CONFIG)
    afficher()
    expect((await screen.findByRole("alert")).textContent).toContain("Impossible de charger la configuration")
    fireEvent.click(screen.getByRole("button", { name: "Réessayer" }))
    await waitFor(() => expect(screen.getByText("Passation")).toBeTruthy())
  })
})
