// @vitest-environment jsdom
import type { ReactNode } from "react"
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, cleanup, renderHook, waitFor } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { AxiosError, type AxiosResponse } from "axios"
import { AuthProvider, useAuth } from "@/context/AuthContext"
import { api } from "@/lib/axios"
import { CLE_BROUILLON_EVALUATION, cleTamponCopie, viderSession } from "@/lib/session"

const UTILISATEUR_STOCKE = { id: 1, nom: "Niang", prenom: "Aminou", email: "etudiant@ept.sn", role: "ETUDIANT" }

function erreurHttp(status: number) {
  const response = { status, data: null, statusText: "", headers: {}, config: {} } as unknown as AxiosResponse
  return new AxiosError("Erreur HTTP", String(status), undefined, undefined, response)
}

function rendre(queryClient: QueryClient) {
  const wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={queryClient}>
      <AuthProvider>{children}</AuthProvider>
    </QueryClientProvider>
  )
  return renderHook(() => useAuth(), { wrapper })
}

describe("AuthContext", () => {
  beforeEach(() => {
    localStorage.clear()
    sessionStorage.clear()
    localStorage.setItem("user", JSON.stringify(UTILISATEUR_STOCKE))
  })

  afterEach(() => {
    cleanup()
    vi.restoreAllMocks()
  })

  it("déconnexion : vide le cache des requêtes, le brouillon et les sauvegardes locales des copies", async () => {
    vi.spyOn(api, "get").mockResolvedValue({ data: { ...UTILISATEUR_STOCKE, token: null } })
    vi.spyOn(api, "post").mockResolvedValue({ status: 204 })
    localStorage.setItem(cleTamponCopie(12), "{}")
    sessionStorage.setItem(CLE_BROUILLON_EVALUATION, "{}")
    const queryClient = new QueryClient()
    queryClient.setQueryData(["copie", 12], { questions: ["énoncé"] })
    const { result } = rendre(queryClient)
    await waitFor(() => expect(result.current.chargement).toBe(false))

    act(() => result.current.logout())

    expect(result.current.user).toBeNull()
    expect(queryClient.getQueryData(["copie", 12])).toBeUndefined()
    expect(localStorage.getItem("user")).toBeNull()
    expect(localStorage.getItem(cleTamponCopie(12))).toBeNull()
    expect(sessionStorage.getItem(CLE_BROUILLON_EVALUATION)).toBeNull()
  })

  it("déconnexion : la session est révoquée côté serveur (cookie envoyé avec la requête)", async () => {
    vi.spyOn(api, "get").mockResolvedValue({ data: { ...UTILISATEUR_STOCKE, token: null } })
    const post = vi.spyOn(api, "post").mockResolvedValue({ status: 204 })
    const { result } = rendre(new QueryClient())
    await waitFor(() => expect(result.current.chargement).toBe(false))

    act(() => result.current.logout())

    expect(post).toHaveBeenCalledWith("/auth/logout")
    expect(localStorage.getItem("user")).toBeNull()
  })

  it("déconnexion sans réseau : la session locale est quand même vidée, sans erreur non gérée", async () => {
    vi.spyOn(api, "get").mockResolvedValue({ data: { ...UTILISATEUR_STOCKE, token: null } })
    vi.spyOn(api, "post").mockRejectedValue(new Error("Network Error"))
    const { result } = rendre(new QueryClient())
    await waitFor(() => expect(result.current.chargement).toBe(false))

    act(() => result.current.logout())
    await act(async () => {
      await Promise.resolve()
    })

    expect(result.current.user).toBeNull()
    expect(localStorage.getItem("user")).toBeNull()
  })

  it("au démarrage, l'utilisateur stocké est revalidé par GET /auth/me (le rôle du localStorage ne fait pas foi)", async () => {
    const get = vi.spyOn(api, "get").mockResolvedValue({
      data: { ...UTILISATEUR_STOCKE, role: "ADMIN", token: null },
    })
    const { result } = rendre(new QueryClient())

    await waitFor(() => expect(result.current.user?.role).toBe("ADMIN"))
    expect(get).toHaveBeenCalledWith("/auth/me")
    const stocke = JSON.parse(localStorage.getItem("user")!)
    expect(stocke.role).toBe("ADMIN")
    expect(stocke).not.toHaveProperty("token")
    expect(localStorage.getItem("token")).toBeNull()
  })

  it("sans session, /auth/me est appelé et l'utilisateur n'est pas connecté", async () => {
    localStorage.clear()
    const get = vi.spyOn(api, "get").mockRejectedValue(erreurHttp(401))

    const { result } = rendre(new QueryClient())

    await waitFor(() => expect(result.current.chargement).toBe(false))
    expect(get).toHaveBeenCalledWith("/auth/me")
    expect(result.current.user).toBeNull()
  })

  it("un utilisateur stocké est effacé si le serveur refuse la session (401)", async () => {
    vi.spyOn(api, "get").mockRejectedValue(erreurHttp(401))

    const { result } = rendre(new QueryClient())

    await waitFor(() => expect(result.current.chargement).toBe(false))
    expect(result.current.user).toBeNull()
    expect(localStorage.getItem("user")).toBeNull()
  })

  it("réseau absent au démarrage : le cache utilisateur est conservé", async () => {
    vi.spyOn(api, "get").mockRejectedValue(new AxiosError("Network Error"))

    const { result } = rendre(new QueryClient())

    await waitFor(() => expect(result.current.chargement).toBe(false))
    expect(result.current.user?.email).toBe(UTILISATEUR_STOCKE.email)
    expect(localStorage.getItem("user")).not.toBeNull()
  })

  it("connexion d'un autre compte après un jeton expiré : ses données (cache, réponses locales) sont effacées", async () => {
    viderSession({ garderTamponsCopies: true })
    localStorage.setItem(cleTamponCopie(12), "{}")
    vi.spyOn(api, "get").mockRejectedValue(erreurHttp(401))
    vi.spyOn(api, "post").mockResolvedValue({ data: { ...UTILISATEUR_STOCKE, email: "autre@ept.sn", token: "jeton-b" } })
    const queryClient = new QueryClient()
    queryClient.setQueryData(["copie", 12], { questions: ["énoncé de A"] })
    const { result } = rendre(queryClient)
    await waitFor(() => expect(result.current.chargement).toBe(false))

    await act(async () => {
      await result.current.login("autre@ept.sn", "motDePasse")
    })

    expect(localStorage.getItem(cleTamponCopie(12))).toBeNull()
    expect(queryClient.getQueryData(["copie", 12])).toBeUndefined()
    expect(localStorage.getItem("token")).toBeNull()
    expect(result.current.user?.email).toBe("autre@ept.sn")
  })

  it("le même étudiant qui se reconnecte après un jeton expiré retrouve ses réponses non envoyées", async () => {
    viderSession({ garderTamponsCopies: true })
    localStorage.setItem(cleTamponCopie(12), "{}")
    vi.spyOn(api, "get").mockRejectedValue(erreurHttp(401))
    vi.spyOn(api, "post").mockResolvedValue({ data: { ...UTILISATEUR_STOCKE, token: "jeton-a2" } })
    const { result } = rendre(new QueryClient())
    await waitFor(() => expect(result.current.chargement).toBe(false))

    await act(async () => {
      await result.current.login(" Etudiant@ept.sn", "motDePasse")
    })

    expect(localStorage.getItem(cleTamponCopie(12))).not.toBeNull()
  })

  it("connexion d'un autre compte sans déconnexion préalable : la session précédente est effacée", async () => {
    localStorage.setItem(cleTamponCopie(12), "{}")
    sessionStorage.setItem(CLE_BROUILLON_EVALUATION, "{}")
    vi.spyOn(api, "get").mockResolvedValue({ data: { ...UTILISATEUR_STOCKE, token: null } })
    vi.spyOn(api, "post").mockResolvedValue({ data: { ...UTILISATEUR_STOCKE, email: "prof@ept.sn", role: "ENSEIGNANT", token: "jeton-p" } })
    const { result } = rendre(new QueryClient())
    await waitFor(() => expect(result.current.chargement).toBe(false))

    await act(async () => {
      await result.current.login("prof@ept.sn", "motDePasse")
    })

    expect(localStorage.getItem(cleTamponCopie(12))).toBeNull()
    expect(sessionStorage.getItem(CLE_BROUILLON_EVALUATION)).toBeNull()
    expect(result.current.user?.email).toBe("prof@ept.sn")
    expect(localStorage.getItem("token")).toBeNull()
  })
})
