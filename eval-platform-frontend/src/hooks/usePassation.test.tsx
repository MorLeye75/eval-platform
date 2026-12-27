// @vitest-environment jsdom
import type { ReactNode } from "react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, cleanup, renderHook, waitFor } from "@testing-library/react"
import { AxiosError, AxiosHeaders, type InternalAxiosRequestConfig } from "axios"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { usePassation } from "@/hooks/usePassation"
import { demarrerEpreuve, sauvegarderReponses, signalerChangementOnglet, soumettreCopie } from "@/lib/passation"
import type { CopieEnCours, QuestionExamen, ReponseItem } from "@/types"

const navigate = vi.fn()
vi.mock("react-router-dom", async (original) => ({
  ...(await original<typeof import("react-router-dom")>()),
  useNavigate: () => navigate,
}))
vi.mock("@/lib/passation", async (original) => ({
  ...(await original<typeof import("@/lib/passation")>()),
  demarrerEpreuve: vi.fn(),
  sauvegarderReponses: vi.fn(),
  soumettreCopie: vi.fn(),
  signalerChangementOnglet: vi.fn(),
}))

const COPIE: CopieEnCours = {
  id: 12,
  evaluationId: 7,
  titreEvaluation: "Structures de données",
  descriptionEvaluation: null,
  statut: "EN_COURS",
  dateDebut: "2026-11-07T10:00:00",
  dateRemise: null,
  versionReponses: 0,
  dureeMinutes: 30,
  tempsRestantSecondes: 1800,
  nbChangementsOnglet: 0,
  questions: [],
}

const config = { url: "/soumissions/12/soumettre", headers: new AxiosHeaders() } as InternalAxiosRequestConfig
/** Délai Axios dépassé : la requête est partie, mais aucune réponse n'est revenue. */
const delaiDepasse = () => new AxiosError("timeout of 15000ms exceeded", "ECONNABORTED", config)
const conflit = (code: string) =>
  new AxiosError("conflit", "409", config, null, { status: 409, statusText: "", headers: {}, config, data: { code } })

// Fonctions stables, comme dans les pages de passation
const depuisCopie = () => ({})
const versReponses = () => []
const compterTraitees = () => 0

function monter() {
  const queryClient = new QueryClient()
  const wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
  )
  return renderHook(() => usePassation({ evaluationId: "7", depuisCopie, versReponses, compterTraitees }), { wrapper })
}

describe("usePassation : soumission (DS-01)", () => {
  beforeEach(() => {
    localStorage.clear()
    navigate.mockReset()
    vi.mocked(demarrerEpreuve).mockResolvedValue(COPIE)
  })

  afterEach(() => {
    cleanup()
    vi.mocked(soumettreCopie).mockReset()
  })

  it("remise expirée côté navigateur mais reçue par le serveur : le réessai mène à la confirmation", async () => {
    // Le serveur est idempotent : une copie déjà remise renvoie 200 « Cette copie a déjà été transmise. »
    vi.mocked(soumettreCopie).mockRejectedValueOnce(delaiDepasse()).mockResolvedValueOnce("2026-11-07T10:42:13.51")
    const { result } = monter()
    await waitFor(() => expect(result.current.chargement).toBe(false))

    await act(async () => {
      await result.current.soumettre()
    })
    expect(navigate).not.toHaveBeenCalled()
    expect(result.current.erreurSoumission).toContain("soumission a échoué")
    expect(result.current.soumissionEnCours).toBe(false)

    await act(async () => {
      await result.current.soumettre()
    })
    // Heure de remise donnée par le serveur, pas celle du navigateur
    expect(navigate).toHaveBeenCalledWith(
      "/examen/7/confirmation",
      expect.objectContaining({ state: expect.objectContaining({ dateRemise: "2026-11-07T10:42:13.51" }) })
    )
    expect(sauvegarderReponses).not.toHaveBeenCalled() // rien de modifié : pas de sauvegarde avant la remise
  })

  it("temps dépassé au-delà de la marge (409 TEMPS_EXPIRE) : écran d'expiration", async () => {
    vi.mocked(soumettreCopie).mockRejectedValueOnce(conflit("TEMPS_EXPIRE"))
    const { result } = monter()
    await waitFor(() => expect(result.current.chargement).toBe(false))

    await act(async () => {
      await result.current.soumettre()
    })

    expect(navigate).toHaveBeenCalledWith("/examen/7/expiration", expect.anything())
  })

  it("anti-triche : le compteur repart de celui du serveur, et chaque sortie de la page lui est signalée", async () => {
    vi.mocked(demarrerEpreuve).mockResolvedValue({ ...COPIE, nbChangementsOnglet: 2 })
    vi.mocked(signalerChangementOnglet).mockResolvedValue(3)
    const { result } = monter()
    await waitFor(() => expect(result.current.chargement).toBe(false))
    expect(result.current.changementsOnglet).toBe(2)
    expect(signalerChangementOnglet).not.toHaveBeenCalled()

    Object.defineProperty(document, "hidden", { configurable: true, get: () => true })
    await act(async () => {
      document.dispatchEvent(new Event("visibilitychange"))
    })
    Object.defineProperty(document, "hidden", { configurable: true, get: () => false })

    expect(signalerChangementOnglet).toHaveBeenCalledWith(12, null)
    await waitFor(() => expect(result.current.changementsOnglet).toBe(3)) // valeur du serveur
  })
})

describe("usePassation : rechargement après une sauvegarde dont la réponse s'est perdue (DS-02)", () => {
  type Textes = Record<number, string>
  const question = (texte: string | null): QuestionExamen => ({
    id: 5,
    enonce: "Expliquez le tas binaire",
    ordre: 1,
    points: 4,
    type: "OUVERTE",
    estChoixMultiple: null,
    choixPossibles: [],
    casDeTestsVisibles: [],
    reponseActuelle: texte === null ? null : { questionId: 5, texteSoumis: texte },
  })
  const depuisCopieTextes = (questions: QuestionExamen[]): Textes =>
    Object.fromEntries(questions.flatMap((q) => (q.reponseActuelle?.texteSoumis ? [[q.id, q.reponseActuelle.texteSoumis]] : [])))
  const versReponsesTextes = (r: Textes): ReponseItem[] =>
    Object.entries(r).map(([id, texte]) => ({ questionId: Number(id), texteSoumis: texte }))

  function monterTextes() {
    const queryClient = new QueryClient()
    const wrapper = ({ children }: { children: ReactNode }) => (
      <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
    )
    return renderHook(
      () =>
        usePassation<Textes>({
          evaluationId: "7",
          depuisCopie: depuisCopieTextes,
          versReponses: versReponsesTextes,
          compterTraitees: (r) => Object.keys(r).length,
        }),
      { wrapper }
    )
  }

  beforeEach(() => {
    localStorage.clear()
    vi.mocked(sauvegarderReponses).mockReset()
  })

  afterEach(() => cleanup())

  it("les réponses tapées après l'envoi perdu sont restaurées, puis envoyées sur la version du serveur", async () => {
    vi.mocked(demarrerEpreuve).mockResolvedValue({ ...COPIE, questions: [question(null)] })
    // Le serveur enregistre la sauvegarde (version 0 → 1), mais sa réponse n'arrive jamais
    vi.mocked(sauvegarderReponses).mockRejectedValueOnce(delaiDepasse())
    const premier = monterTextes()
    await waitFor(() => expect(premier.result.current.chargement).toBe(false))

    act(() => premier.result.current.setReponses({ 5: "Un arbre" }))
    await act(async () => {
      await premier.result.current.sauvegarderMaintenant()
    })
    act(() => premier.result.current.setReponses({ 5: "Un arbre binaire presque complet" }))
    premier.unmount()

    // F5 : la copie du serveur contient l'envoi resté sans réponse, en version 1
    vi.mocked(demarrerEpreuve).mockResolvedValue({ ...COPIE, versionReponses: 1, questions: [question("Un arbre")] })
    vi.mocked(sauvegarderReponses).mockResolvedValue({ dateSauvegarde: "2026-11-07T10:05:00", versionReponses: 2 } as never)
    const second = monterTextes()
    await waitFor(() => expect(second.result.current.chargement).toBe(false))

    expect(second.result.current.reponses).toEqual({ 5: "Un arbre binaire presque complet" })
    await act(async () => {
      await second.result.current.sauvegarderMaintenant()
    })
    expect(sauvegarderReponses).toHaveBeenLastCalledWith(
      12,
      [{ questionId: 5, texteSoumis: "Un arbre binaire presque complet" }],
      1
    )
  })

  it("copie enregistrée ailleurs entre-temps (contenu différent) : les réponses du serveur font foi", async () => {
    vi.mocked(demarrerEpreuve).mockResolvedValue({ ...COPIE, questions: [question(null)] })
    vi.mocked(sauvegarderReponses).mockRejectedValueOnce(delaiDepasse())
    const premier = monterTextes()
    await waitFor(() => expect(premier.result.current.chargement).toBe(false))

    act(() => premier.result.current.setReponses({ 5: "Un arbre" }))
    await act(async () => {
      await premier.result.current.sauvegarderMaintenant()
    })
    act(() => premier.result.current.setReponses({ 5: "Un arbre binaire" }))
    premier.unmount()

    // Version 1 venue d'un autre appareil : ce n'est pas notre envoi
    vi.mocked(demarrerEpreuve).mockResolvedValue({ ...COPIE, versionReponses: 1, questions: [question("Autre appareil")] })
    const second = monterTextes()
    await waitFor(() => expect(second.result.current.chargement).toBe(false))

    expect(second.result.current.reponses).toEqual({ 5: "Autre appareil" })
    expect(localStorage.getItem("passation-copie-12-conflit")).not.toBeNull() // mis de côté, pas détruit
  })
})

describe("usePassation : chrono recalé sur le serveur (DS-01)", () => {
  beforeEach(() => {
    localStorage.clear()
    navigate.mockReset()
    vi.mocked(demarrerEpreuve).mockReset()
    vi.mocked(sauvegarderReponses).mockReset()
    vi.mocked(soumettreCopie).mockReset()
  })

  afterEach(() => cleanup())

  it("fin du chrono du navigateur alors que le serveur accorde encore du temps : pas de remise, chrono recalé", async () => {
    // Horloge du PC en avance, ou tiers-temps accordé depuis le chargement de la page
    vi.mocked(demarrerEpreuve)
      .mockResolvedValueOnce({ ...COPIE, tempsRestantSecondes: 0 })
      .mockResolvedValueOnce({ ...COPIE, tempsRestantSecondes: 600 })
    const { result } = monter()

    await waitFor(() => expect(result.current.tempsRestantFormate).toBe("10:00"))
    expect(soumettreCopie).not.toHaveBeenCalled()
    expect(navigate).not.toHaveBeenCalled()
  })

  it("fin du chrono confirmée par le serveur : la copie est remise", async () => {
    vi.mocked(demarrerEpreuve)
      .mockResolvedValueOnce({ ...COPIE, tempsRestantSecondes: 0 })
      .mockResolvedValueOnce({ ...COPIE, tempsRestantSecondes: 0 })
    vi.mocked(soumettreCopie).mockResolvedValue("2026-11-07T10:30:00")
    monter()

    await waitFor(() => expect(navigate).toHaveBeenCalledWith("/examen/7/expiration", expect.anything()))
    expect(soumettreCopie).toHaveBeenCalledTimes(1)
  })

  it("serveur injoignable à la fin du chrono : la remise part quand même (comportement d'avant)", async () => {
    vi.mocked(demarrerEpreuve)
      .mockResolvedValueOnce({ ...COPIE, tempsRestantSecondes: 0 })
      .mockRejectedValueOnce(delaiDepasse())
    vi.mocked(soumettreCopie).mockResolvedValue("2026-11-07T10:30:00")
    monter()

    await waitFor(() => expect(soumettreCopie).toHaveBeenCalledTimes(1))
  })

  it("chaque sauvegarde recale le chrono sur le temps restant du serveur", async () => {
    vi.mocked(demarrerEpreuve).mockResolvedValue(COPIE) // 30:00
    vi.mocked(sauvegarderReponses).mockResolvedValue({
      dateSauvegarde: "2026-11-07T10:05:00",
      message: "ok",
      nbReponses: 0,
      versionReponses: 1,
      tempsRestantSecondes: 2700, // tiers-temps accordé : 45 min restantes
    })
    const { result } = monter()
    await waitFor(() => expect(result.current.chargement).toBe(false))

    act(() => result.current.setReponses({ modifie: true } as never))
    await act(async () => {
      await result.current.sauvegarderMaintenant()
    })

    expect(result.current.tempsRestantFormate).toBe("45:00")
  })
})

describe("usePassation : remise avec des réponses refusées par le serveur (400)", () => {
  const refus = () =>
    new AxiosError("refus", "ERR_BAD_REQUEST", config, null, {
      status: 400,
      statusText: "",
      headers: {},
      config,
      data: { detail: "Langage non pris en charge" },
    })

  beforeEach(() => {
    localStorage.clear()
    navigate.mockReset()
    vi.mocked(demarrerEpreuve).mockReset().mockResolvedValue(COPIE)
    vi.mocked(sauvegarderReponses).mockReset().mockRejectedValue(refus())
    vi.mocked(soumettreCopie).mockReset().mockResolvedValue("2026-11-07T10:20:00")
  })

  afterEach(() => cleanup())

  it("premier clic : explication (pas « vérifiez votre connexion ») ; second clic : la copie est remise sans elles", async () => {
    const { result } = monter()
    await waitFor(() => expect(result.current.chargement).toBe(false))
    act(() => result.current.setReponses({ modifie: true } as never))

    await act(async () => {
      await result.current.soumettre()
    })
    expect(soumettreCopie).not.toHaveBeenCalled()
    expect(result.current.erreurSoumission).toContain("refusé")
    expect(result.current.erreurSoumission).not.toContain("connexion")
    expect(result.current.soumissionEnCours).toBe(false)

    await act(async () => {
      await result.current.soumettre()
    })
    expect(soumettreCopie).toHaveBeenCalledTimes(1)
    expect(navigate).toHaveBeenCalledWith("/examen/7/confirmation", expect.anything())
  })
})

describe("V2 — usePassation : une seule session active par copie", () => {
  beforeEach(() => {
    localStorage.clear()
    navigate.mockReset()
    vi.mocked(demarrerEpreuve).mockResolvedValue({ ...COPIE, sessionPassation: "s-a" })
  })
  afterEach(() => {
    cleanup()
    vi.mocked(soumettreCopie).mockReset()
    vi.mocked(demarrerEpreuve).mockReset()
  })

  it("la session de l'onglet accompagne la remise", async () => {
    vi.mocked(soumettreCopie).mockResolvedValue("2026-12-02T10:00:00")
    const { result } = monter()
    await waitFor(() => expect(result.current.chargement).toBe(false))
    await act(async () => {
      await result.current.soumettre()
    })
    expect(soumettreCopie).toHaveBeenCalledWith(12, "s-a")
  })

  it("remise refusée (409 SESSION_REMPLACEE) : page bloquée, pas de sortie de l'épreuve ; « Continuer ici » reprend la copie", async () => {
    vi.mocked(soumettreCopie).mockRejectedValue(conflit("SESSION_REMPLACEE"))
    const { result } = monter()
    await waitFor(() => expect(result.current.chargement).toBe(false))
    await act(async () => {
      await result.current.soumettre()
    })
    expect(result.current.sessionRemplacee).toBe(true)
    expect(navigate).not.toHaveBeenCalled()
    expect(result.current.erreurSoumission).toBeNull()

    vi.mocked(demarrerEpreuve).mockResolvedValue({ ...COPIE, sessionPassation: "s-b" })
    await act(async () => {
      await result.current.reprendreIci()
    })
    await waitFor(() => expect(result.current.session).toBe("s-b"))
    expect(result.current.sessionRemplacee).toBe(false)
  })

  it("revue : onglet remplacé, son chrono s'arrête ; à la fin, il ne relance pas la copie (pas de vol de la session active)", async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    try {
      vi.mocked(demarrerEpreuve).mockResolvedValue({ ...COPIE, sessionPassation: "s-a", tempsRestantSecondes: 3 })
      vi.mocked(soumettreCopie).mockRejectedValue(conflit("SESSION_REMPLACEE"))
      const { result } = monter()
      await waitFor(() => expect(result.current.chargement).toBe(false))
      await act(async () => {
        await result.current.soumettre()
      })
      expect(result.current.sessionRemplacee).toBe(true)
      const appels = vi.mocked(demarrerEpreuve).mock.calls.length
      const remises = vi.mocked(soumettreCopie).mock.calls.length

      await act(async () => {
        await vi.advanceTimersByTimeAsync(10_000)
      })
      expect(vi.mocked(demarrerEpreuve).mock.calls.length).toBe(appels)
      expect(vi.mocked(soumettreCopie).mock.calls.length).toBe(remises)
    } finally {
      vi.useRealTimers()
    }
  })

  it("revue : « Continuer ici » ne débloque la page qu'une fois la copie reprise par le serveur", async () => {
    vi.mocked(soumettreCopie).mockRejectedValue(conflit("SESSION_REMPLACEE"))
    const { result } = monter()
    await waitFor(() => expect(result.current.chargement).toBe(false))
    await act(async () => {
      await result.current.soumettre()
    })
    let reprendre: (c: CopieEnCours) => void = () => {}
    vi.mocked(demarrerEpreuve).mockImplementation(() => new Promise((ok) => { reprendre = ok }))
    act(() => { void result.current.reprendreIci() })
    // Reprise pas encore confirmée : la page reste bloquée, l'ancienne session ne repart pas
    expect(result.current.sessionRemplacee).toBe(true)
    await act(async () => { reprendre({ ...COPIE, sessionPassation: "s-b" }) })
    await waitFor(() => expect(result.current.sessionRemplacee).toBe(false))
    expect(result.current.session).toBe("s-b")
  })

  it("revue : la copie renvoyée par le quiz (sans session) garde la session de l'onglet", async () => {
    const { result } = monter()
    await waitFor(() => expect(result.current.session).toBe("s-a"))
    act(() => result.current.remplacerCopie({ ...COPIE, versionReponses: 5, sessionPassation: null }))
    // Attendre que la nouvelle copie soit prise en compte, puis vérifier la session
    await waitFor(() => expect(result.current.copie?.versionReponses).toBe(5))
    expect(result.current.session).toBe("s-a")
  })

  it("changement d'onglet refusé (409 SESSION_REMPLACEE) : verrouille aussitôt l'onglet remplacé", async () => {
    vi.mocked(signalerChangementOnglet).mockRejectedValueOnce(conflit("SESSION_REMPLACEE"))
    const { result } = monter()
    await waitFor(() => expect(result.current.chargement).toBe(false))

    Object.defineProperty(document, "hidden", { configurable: true, get: () => true })
    await act(async () => {
      document.dispatchEvent(new Event("visibilitychange"))
    })
    Object.defineProperty(document, "hidden", { configurable: true, get: () => false })

    await waitFor(() => expect(result.current.sessionRemplacee).toBe(true))
  })
})
