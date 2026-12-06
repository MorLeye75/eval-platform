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

  it("plein écran exigé et quitté : épreuve masquée (mais gardée en place) jusqu'au retour en plein écran", () => {
    const { entrerPleinEcran } = afficher({ pleinEcranExige: true, pleinEcranRequis: true })
    // Revue : toujours montée (éditeur, chrono de la question), seulement cachée et retirée de la lecture d'écran
    const question = screen.getByText("Question 1")
    expect(question.closest("[hidden]")).not.toBeNull()
    expect(question.closest("[aria-hidden='true']")).not.toBeNull()
    fireEvent.click(screen.getByRole("button", { name: /Passer en plein écran/ }))
    expect(entrerPleinEcran).toHaveBeenCalled()
  })

  it("revue : plein écran impossible sur l'appareil : l'épreuve s'affiche, avec une explication", () => {
    afficher({ pleinEcranExige: true, pleinEcranImpossible: true })
    const question = screen.getByText("Question 1")
    expect(question.closest("[hidden]")).toBeNull()
    expect(screen.getByRole("status").textContent).toContain("ne permet pas le plein écran")
  })
})
