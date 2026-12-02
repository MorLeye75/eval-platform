// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from "@testing-library/react"
import { MemoryRouter } from "react-router-dom"
import { afterEach, describe, expect, it, vi } from "vitest"
import CadreSurveillance from "./CadreSurveillance"

function afficher(props: Partial<Parameters<typeof CadreSurveillance>[0]> = {}) {
  const reprendreIci = vi.fn()
  const entrerPleinEcran = vi.fn()
  render(
    <MemoryRouter>
      <CadreSurveillance sessionRemplacee={false} reprendreIci={reprendreIci} pleinEcranRequis={false}
                         entrerPleinEcran={entrerPleinEcran} pleinEcranExige={false} {...props}>
        <p>Question 1</p>
      </CadreSurveillance>
    </MemoryRouter>,
  )
  return { reprendreIci, entrerPleinEcran }
}

describe("V2 — cadre de l'épreuve surveillée", () => {
  afterEach(() => cleanup())

  it("épreuve affichée, avec ce qui est signalé dit en clair", () => {
    afficher()
    expect(screen.getByText("Question 1")).toBeTruthy()
    expect(screen.getByText(/Épreuve surveillée/)).toBeTruthy()
    expect(screen.getByText(/c'est lui qui décide/)).toBeTruthy()
  })

  it("copie ouverte ailleurs : épreuve masquée, « Continuer ici » la reprend", () => {
    const { reprendreIci } = afficher({ sessionRemplacee: true })
    expect(screen.queryByText("Question 1")).toBeNull()
    expect(screen.getByRole("alert").textContent).toContain("ouverte dans un autre onglet")
    fireEvent.click(screen.getByRole("button", { name: /Continuer ici/ }))
    expect(reprendreIci).toHaveBeenCalled()
  })

  it("plein écran exigé et quitté : épreuve masquée jusqu'au retour en plein écran", () => {
    const { entrerPleinEcran } = afficher({ pleinEcranExige: true, pleinEcranRequis: true })
    expect(screen.queryByText("Question 1")).toBeNull()
    fireEvent.click(screen.getByRole("button", { name: /Passer en plein écran/ }))
    expect(entrerPleinEcran).toHaveBeenCalled()
  })
})
