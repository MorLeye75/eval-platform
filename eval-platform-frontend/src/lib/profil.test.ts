// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from "vitest"
import { api } from "@/lib/axios"
import { changerMotDePasse } from "@/lib/profil"

vi.mock("@/lib/axios", () => ({ api: { get: vi.fn(), put: vi.fn() } }))

describe("changement de son mot de passe", () => {
  beforeEach(() => {
    vi.clearAllMocks()
    localStorage.clear()
  })

  it("appelle le serveur ; le nouveau cookie de session est posé par la réponse, pas dans le navigateur", async () => {
    vi.mocked(api.put).mockResolvedValue({ data: { token: "nouveau" } })

    await changerMotDePasse("actuel", "nouveauMotDePasse1")

    expect(api.put).toHaveBeenCalledWith("/profil/mot-de-passe", { motDePasseActuel: "actuel", nouveauMotDePasse: "nouveauMotDePasse1" })
    expect(localStorage.getItem("token")).toBeNull()
  })

  it("refus du serveur : rien n'est enregistré dans le navigateur", async () => {
    vi.mocked(api.put).mockRejectedValue(new Error("400"))

    await expect(changerMotDePasse("faux", "nouveauMotDePasse1")).rejects.toThrow()
    expect(localStorage.getItem("token")).toBeNull()
  })
})
