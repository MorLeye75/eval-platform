// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { AxiosError, type AxiosResponse } from "axios"
import { api } from "@/lib/axios"
import {
  demarrerEpreuve,
  estCopieVerrouillee,
  estSessionRemplacee,
  questionQuizSuivante,
  sauvegarderReponses,
  signalerCollage,
  signalerEcranEtendu,
  soumettreCopie,
} from "@/lib/passation"

vi.mock("@/lib/axios", () => ({ api: { get: vi.fn(), post: vi.fn(), put: vi.fn() } }))

function erreurHttp(status: number, data: unknown = {}) {
  const response = { status, data, statusText: "", headers: {}, config: {} } as unknown as AxiosResponse
  return new AxiosError("Erreur HTTP", "ERR_BAD_REQUEST", undefined, undefined, response)
}

describe("V2 — une seule session de passation par copie", () => {
  beforeEach(() => sessionStorage.clear())
  afterEach(() => vi.clearAllMocks())

  it("premier chargement de l'onglet : pas d'en-tête ; la session reçue est gardée pour cet onglet", async () => {
    vi.mocked(api.post).mockResolvedValue({ data: { id: 9, sessionPassation: "s-1" } })
    await demarrerEpreuve("4")
    expect(api.post).toHaveBeenCalledWith("/soumissions/evaluations/4/demarrer")
    expect(sessionStorage.getItem("session-passation-4")).toBe("s-1")
  })

  it("rechargement (F5) : la session de l'onglet est renvoyée, le serveur la reconnaît", async () => {
    sessionStorage.setItem("session-passation-4", "s-1")
    vi.mocked(api.post).mockResolvedValue({ data: { id: 9, sessionPassation: "s-1" } })
    await demarrerEpreuve("4")
    expect(api.post).toHaveBeenCalledWith("/soumissions/evaluations/4/demarrer", undefined,
      { headers: { "X-Session-Passation": "s-1" } })
  })

  it("sauvegarde, remise et quiz portent l'en-tête de session quand il est connu", async () => {
    vi.mocked(api.put).mockResolvedValue({ data: {} })
    vi.mocked(api.post).mockResolvedValue({ data: {} })
    const entete = { headers: { "X-Session-Passation": "s-2" } }
    await sauvegarderReponses(9, [], 3, "s-2")
    expect(api.put).toHaveBeenCalledWith("/soumissions/9/sauvegarder", { reponses: [], versionAttendue: 3 }, entete)
    await soumettreCopie(9, "s-2")
    expect(api.post).toHaveBeenCalledWith("/soumissions/9/soumettre", undefined, entete)
    await questionQuizSuivante(9, 1, "s-2")
    expect(api.post).toHaveBeenCalledWith("/soumissions/9/quiz/suivante", { indexActuel: 1 }, entete)
  })

  it("sans session connue : les appels restent ceux d'avant la V2", async () => {
    vi.mocked(api.put).mockResolvedValue({ data: {} })
    await sauvegarderReponses(9, [], null)
    expect(api.put).toHaveBeenCalledWith("/soumissions/9/sauvegarder", { reponses: [], versionAttendue: null })
  })

  it("409 SESSION_REMPLACEE : copie reprise ailleurs, ce n'est pas une copie verrouillée", () => {
    const err = erreurHttp(409, { code: "SESSION_REMPLACEE" })
    expect(estSessionRemplacee(err)).toBe(true)
    expect(estCopieVerrouillee(err)).toBe(false)
    expect(estSessionRemplacee(erreurHttp(409, { code: "VERSION_OBSOLETE" }))).toBe(false)
  })
})

describe("V2 — signalements anti-triche (jamais le texte collé)", () => {
  afterEach(() => vi.clearAllMocks())

  it("collage : seulement la longueur et la question", async () => {
    vi.mocked(api.post).mockResolvedValue({ data: { signale: true } })
    await signalerCollage(9, 240, 31, "s-3")
    expect(api.post).toHaveBeenCalledWith("/soumissions/9/signalements", { type: "COLLAGE_EXTERNE", longueur: 240, questionId: 31 },
      { headers: { "X-Session-Passation": "s-3" } })
  })

  it("écran étendu", async () => {
    vi.mocked(api.post).mockResolvedValue({ data: { signale: true } })
    await signalerEcranEtendu(9, "s-3")
    expect(api.post).toHaveBeenCalledWith("/soumissions/9/signalements", { type: "ECRAN_ETENDU" },
      { headers: { "X-Session-Passation": "s-3" } })
  })
})
