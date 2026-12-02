// @vitest-environment jsdom
import { act, cleanup, renderHook } from "@testing-library/react"
import { afterEach, describe, expect, it, vi } from "vitest"
import { useSurveillance } from "./useSurveillance"

/** Événement presse-papiers avec du texte (jsdom ne fournit pas ClipboardEvent.clipboardData). */
function evenement(type: "copy" | "paste", texte: string, cible: EventTarget = document.body) {
  const e = new Event(type, { bubbles: true, cancelable: true }) as Event & { clipboardData: unknown }
  e.clipboardData = { getData: () => texte }
  cible.dispatchEvent(e)
}

function definirPleinEcran(element: Element | null) {
  Object.defineProperty(document, "fullscreenElement", { configurable: true, get: () => element })
}

describe("V2 — surveillance pendant l'épreuve", () => {
  afterEach(() => {
    cleanup()
    definirPleinEcran(null)
    Object.defineProperty(window.screen, "isExtended", { configurable: true, value: undefined })
    document.body.innerHTML = ""
  })

  it("collage venu de l'extérieur au-delà du seuil : signalé avec sa longueur et la question", () => {
    const onCollageExterne = vi.fn()
    renderHook(() => useSurveillance({ actif: true, pleinEcranExige: false, seuilCollage: 30, onCollageExterne }))
    const zone = document.createElement("div")
    zone.setAttribute("data-question-id", "31")
    const champ = document.createElement("textarea")
    zone.appendChild(champ)
    document.body.appendChild(zone)

    evenement("paste", "x".repeat(29), champ)
    expect(onCollageExterne).not.toHaveBeenCalled()
    evenement("paste", "y".repeat(120), champ)
    expect(onCollageExterne).toHaveBeenCalledWith(120, 31)
  })

  it("copier dans l'épreuve puis coller (même reformaté) : rien n'est signalé", () => {
    const onCollageExterne = vi.fn()
    renderHook(() => useSurveillance({ actif: true, pleinEcranExige: false, seuilCollage: 30, onCollageExterne }))
    const ligne = "int somme = a + b; return somme * facteur;"
    evenement("copy", ligne)
    evenement("paste", ligne.replace(/ /g, "  "))
    expect(onCollageExterne).not.toHaveBeenCalled()
  })

  it("revue : copie dans une zone de texte (Firefox, Safari : pas de sélection de page) puis collage : rien n'est signalé", () => {
    const onCollageExterne = vi.fn()
    renderHook(() => useSurveillance({ actif: true, pleinEcranExige: false, seuilCollage: 30, onCollageExterne }))
    const champ = document.createElement("textarea")
    champ.value = "Début. Le protocole TCP numérote les segments et retransmet les pertes. Fin."
    document.body.appendChild(champ)
    champ.setSelectionRange(7, 70)
    const copie = new Event("copy", { bubbles: true, cancelable: true }) as Event & { clipboardData: unknown }
    copie.clipboardData = { getData: () => "" }   // presse-papiers encore vide pendant l'événement
    champ.dispatchEvent(copie)
    evenement("paste", champ.value.substring(7, 70), champ)
    expect(onCollageExterne).not.toHaveBeenCalled()
  })

  it("inactive (copie remise) : aucun signalement", () => {
    const onCollageExterne = vi.fn()
    renderHook(() => useSurveillance({ actif: false, pleinEcranExige: true, seuilCollage: 30, onCollageExterne }))
    evenement("paste", "z".repeat(200))
    expect(onCollageExterne).not.toHaveBeenCalled()
  })

  it("plein écran exigé : épreuve masquée tant qu'on n'y est pas, chaque sortie est signalée", async () => {
    const onSortiePleinEcran = vi.fn()
    const requestFullscreen = vi.fn(async () => definirPleinEcran(document.documentElement))
    Object.defineProperty(document.documentElement, "requestFullscreen", { configurable: true, value: requestFullscreen })
    const { result } = renderHook(() =>
      useSurveillance({ actif: true, pleinEcranExige: true, seuilCollage: 30, onSortiePleinEcran }))
    expect(result.current.pleinEcranRequis).toBe(true)

    await act(() => result.current.entrerPleinEcran())
    expect(requestFullscreen).toHaveBeenCalled()
    expect(result.current.pleinEcranRequis).toBe(false)
    expect(onSortiePleinEcran).not.toHaveBeenCalled()

    act(() => {
      definirPleinEcran(null)
      document.dispatchEvent(new Event("fullscreenchange"))
    })
    expect(onSortiePleinEcran).toHaveBeenCalledTimes(1)
    expect(result.current.pleinEcranRequis).toBe(true)
  })

  it("revue : appareil sans plein écran (iPhone) : l'épreuve n'est pas bloquée, l'enseignant est prévenu une fois", () => {
    Object.defineProperty(document.documentElement, "requestFullscreen", { configurable: true, value: undefined })
    const onPleinEcranImpossible = vi.fn()
    const { result, rerender } = renderHook(() =>
      useSurveillance({ actif: true, pleinEcranExige: true, seuilCollage: 30, onPleinEcranImpossible }))
    rerender()
    expect(result.current.pleinEcranRequis).toBe(false)
    expect(result.current.pleinEcranImpossible).toBe(true)
    expect(onPleinEcranImpossible).toHaveBeenCalledTimes(1)
  })

  it("revue : plein écran refusé par le navigateur : l'épreuve s'affiche, l'enseignant est prévenu, rien d'avalé en silence", async () => {
    const requestFullscreen = vi.fn(async () => { throw new Error("refusé") })
    Object.defineProperty(document.documentElement, "requestFullscreen", { configurable: true, value: requestFullscreen })
    const onPleinEcranImpossible = vi.fn()
    const { result } = renderHook(() =>
      useSurveillance({ actif: true, pleinEcranExige: true, seuilCollage: 30, onPleinEcranImpossible }))
    expect(result.current.pleinEcranRequis).toBe(true)
    await act(() => result.current.entrerPleinEcran())
    expect(result.current.pleinEcranRequis).toBe(false)
    expect(result.current.pleinEcranImpossible).toBe(true)
    expect(onPleinEcranImpossible).toHaveBeenCalledTimes(1)
  })

  it("plein écran non exigé : jamais masquée", () => {
    const { result } = renderHook(() => useSurveillance({ actif: true, pleinEcranExige: false, seuilCollage: 30 }))
    expect(result.current.pleinEcranRequis).toBe(false)
  })

  it("écran étendu indiqué par le navigateur : signalé une seule fois", () => {
    Object.defineProperty(window.screen, "isExtended", { configurable: true, value: true })
    const onEcranEtendu = vi.fn()
    const { rerender } = renderHook(() => useSurveillance({ actif: true, pleinEcranExige: false, seuilCollage: 30, onEcranEtendu }))
    rerender()
    expect(onEcranEtendu).toHaveBeenCalledTimes(1)
  })
})
