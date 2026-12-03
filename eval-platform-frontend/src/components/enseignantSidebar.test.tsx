// @vitest-environment jsdom
import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { cleanup, render, screen } from "@testing-library/react"
import { MemoryRouter } from "react-router-dom"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { SidebarProvider } from "@/components/ui/sidebar"
import { nombreNonLues } from "@/lib/notifications"
import { EnseignantSidebar } from "./EnseignantSidebar"

vi.mock("@/context/AuthContext", () => ({
  useAuth: () => ({ user: { prenom: "Moussa", nom: "Ndiaye", email: "prof@ept.sn", role: "ENSEIGNANT" }, logout: vi.fn() }),
}))
vi.mock("@/lib/notifications", async (original) => ({
  ...(await original<typeof import("@/lib/notifications")>()),
  nombreNonLues: vi.fn(),
}))

// jsdom n'a pas matchMedia, utilisé par la barre latérale (mobile ou non)
beforeEach(() => {
  window.matchMedia ??= ((query: string) => ({
    matches: false, media: query, onchange: null,
    addEventListener: () => {}, removeEventListener: () => {}, addListener: () => {}, removeListener: () => {},
    dispatchEvent: () => false,
  })) as typeof window.matchMedia
})

function afficher() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  render(
    <QueryClientProvider client={queryClient}>
      <MemoryRouter>
        <SidebarProvider>
          <EnseignantSidebar />
        </SidebarProvider>
      </MemoryRouter>
    </QueryClientProvider>
  )
}

describe("revue — barre latérale enseignante : lien « Notifications » et compteur (réclamations déposées)", () => {
  afterEach(() => {
    cleanup()
    vi.mocked(nombreNonLues).mockReset()
  })

  it("non lues : leur nombre s'affiche à côté de « Notifications », qui mène aux notifications de l'enseignant", async () => {
    vi.mocked(nombreNonLues).mockResolvedValue(3)
    afficher()
    expect((await screen.findByRole("link", { name: /Notifications/ })).getAttribute("href")).toBe("/enseignant/notifications")

    expect(await screen.findByLabelText("3 notifications non lues")).toBeTruthy()
  })

  it("aucune non lue : pas de pastille", async () => {
    vi.mocked(nombreNonLues).mockResolvedValue(0)
    afficher()

    await screen.findByText("Notifications")
    await new Promise((r) => setTimeout(r, 20))
    expect(screen.queryByLabelText(/notifications? non lues?/)).toBeNull()
  })
})
