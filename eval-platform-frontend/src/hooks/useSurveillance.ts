import { useCallback, useEffect, useRef, useState } from "react"

interface UseSurveillanceOptions {
  /** Surveillance active : copie en cours, épreuve affichée. */
  actif: boolean
  /** Plein écran exigé par l'enseignant pour cette épreuve. */
  pleinEcranExige: boolean
  /** Longueur à partir de laquelle un collage venu de l'extérieur est signalé (choisie par l'administrateur). */
  seuilCollage: number
  /** Sortie du plein écran (comptée par le serveur comme un changement d'onglet). */
  onSortiePleinEcran?: () => void
  /** Texte collé qui n'a pas été copié dans l'épreuve : sa longueur et la question, jamais le texte. */
  onCollageExterne?: (longueur: number, questionId: number | null) => void
  /** Second écran branché (navigateurs qui exposent screen.isExtended). */
  onEcranEtendu?: () => void
  /** Revue : plein écran exigé mais impossible (appareil sans plein écran, refus du navigateur), signalé une fois. */
  onPleinEcranImpossible?: () => void
}

/** Le navigateur sait-il passer la page en plein écran ? (Safari sur iPhone : non ; cadre qui l'interdit : non) */
function pleinEcranDisponible() {
  if (typeof document === "undefined") return false
  if (document.fullscreenEnabled === false) return false
  return typeof document.documentElement.requestFullscreen === "function"
}

/**
 * Revue : texte sélectionné dans une zone de texte ou un champ. Firefox et Safari n'exposent pas cette sélection par
 * window.getSelection() : sans ceci, un copier-coller interne à l'épreuve était signalé comme venu de l'extérieur.
 */
function selectionDuChamp(cible: EventTarget | null): string {
  if (!(cible instanceof HTMLTextAreaElement || cible instanceof HTMLInputElement)) return ""
  const { selectionStart: debut, selectionEnd: fin, value } = cible
  return debut !== null && fin !== null && fin > debut ? value.substring(debut, fin) : ""
}

/** Espaces et retours à la ligne ignorés : un copier-coller interne reformaté par l'éditeur reste reconnu. */
const normaliser = (texte: string) => texte.replace(/\s+/g, "")

/** API « Window Management » (Chrome) : absente des types du DOM, et des autres navigateurs. */
type EcranEtendu = Screen & {
  isExtended?: boolean
  addEventListener?: (type: "change", ecouteur: () => void) => void
  removeEventListener?: (type: "change", ecouteur: () => void) => void
}

/**
 * V2 — Surveillance pendant l'épreuve, côté navigateur. Tout ce qui est relevé ici est un indice transmis à l'enseignant,
 * jamais une sanction ; un navigateur modifié peut le contourner, c'est pourquoi les règles qui comptent (temps, session
 * unique) sont contrôlées par le serveur.
 * - plein écran exigé : l'épreuve est masquée tant que la page n'est pas en plein écran ; chaque sortie est signalée ;
 * - collage : un texte collé qui n'a pas été copié dans la page, au-delà du seuil, est signalé (longueur seulement) ;
 * - écran étendu : signalé une fois si le navigateur indique un second écran.
 */
export function useSurveillance({
  actif,
  pleinEcranExige,
  seuilCollage,
  onSortiePleinEcran,
  onCollageExterne,
  onEcranEtendu,
  onPleinEcranImpossible,
}: UseSurveillanceOptions) {
  const [pleinEcran, setPleinEcran] = useState(() => typeof document !== "undefined" && !!document.fullscreenElement)
  // Revue : impossible sur cet appareil (ou refusé) : l'épreuve n'est pas bloquée, l'enseignant en est prévenu
  const [refuse, setRefuse] = useState(false)
  const pleinEcranImpossible = pleinEcranExige && (refuse || !pleinEcranDisponible())
  const rappels = useRef({ onSortiePleinEcran, onCollageExterne, onEcranEtendu, onPleinEcranImpossible })
  useEffect(() => {
    rappels.current = { onSortiePleinEcran, onCollageExterne, onEcranEtendu, onPleinEcranImpossible }
  })
  const impossibleSignale = useRef(false)
  useEffect(() => {
    if (!actif || !pleinEcranImpossible || impossibleSignale.current) return
    impossibleSignale.current = true
    rappels.current.onPleinEcranImpossible?.()
  }, [actif, pleinEcranImpossible])

  // ---------- Plein écran
  useEffect(() => {
    if (!actif || !pleinEcranExige) return
    function changement() {
      const dedans = !!document.fullscreenElement
      setPleinEcran(dedans)
      if (!dedans) rappels.current.onSortiePleinEcran?.()
    }
    document.addEventListener("fullscreenchange", changement)
    return () => document.removeEventListener("fullscreenchange", changement)
  }, [actif, pleinEcranExige])

  const entrerPleinEcran = useCallback(async () => {
    if (!pleinEcranDisponible()) {
      setRefuse(true)
      return
    }
    try {
      await document.documentElement.requestFullscreen()
      const dedans = !!document.fullscreenElement
      setPleinEcran(dedans)
      if (!dedans) setRefuse(true)
    } catch {
      // Revue : refusé par le navigateur. Ne jamais laisser l'étudiant bloqué devant le bouton pendant que le temps
      // s'écoule : il compose sans plein écran, et l'enseignant en est prévenu (signalement unique)
      setRefuse(true)
    }
  }, [])

  // ---------- Collage venu de l'extérieur
  const copieInterne = useRef<string | null>(null)
  useEffect(() => {
    if (!actif) return
    function copie(e: ClipboardEvent) {
      const texte = e.clipboardData?.getData("text/plain") || selectionDuChamp(e.target) || window.getSelection()?.toString() || ""
      if (texte) copieInterne.current = normaliser(texte)
    }
    function colle(e: ClipboardEvent) {
      const texte = e.clipboardData?.getData("text/plain") ?? ""
      if (texte.length < seuilCollage) return
      if (copieInterne.current !== null && normaliser(texte) === copieInterne.current) return
      const cible = e.target instanceof Element ? e.target.closest("[data-question-id]") : null
      const questionId = cible ? Number(cible.getAttribute("data-question-id")) : null
      rappels.current.onCollageExterne?.(texte.length, Number.isFinite(questionId) ? questionId : null)
    }
    document.addEventListener("copy", copie)
    document.addEventListener("cut", copie)
    // Phase de capture : l'éditeur de code (Monaco) traite le collage avant qu'il ne remonte
    document.addEventListener("paste", colle, true)
    return () => {
      document.removeEventListener("copy", copie)
      document.removeEventListener("cut", copie)
      document.removeEventListener("paste", colle, true)
    }
  }, [actif, seuilCollage])

  // ---------- Écran étendu (une fois par page ; le serveur n'en garde qu'une par copie)
  const ecranSignale = useRef(false)
  useEffect(() => {
    if (!actif || typeof window === "undefined") return
    const ecran = window.screen as unknown as EcranEtendu
    function verifier() {
      if (ecran.isExtended === true && !ecranSignale.current) {
        ecranSignale.current = true
        rappels.current.onEcranEtendu?.()
      }
    }
    verifier()
    ecran.addEventListener?.("change", verifier)
    return () => ecran.removeEventListener?.("change", verifier)
  }, [actif])

  return {
    /** L'épreuve doit être masquée : plein écran exigé, possible, et pas (ou plus) en plein écran. */
    pleinEcranRequis: actif && pleinEcranExige && !pleinEcran && !pleinEcranImpossible,
    /** Plein écran exigé mais impossible sur cet appareil : l'étudiant compose sans, l'enseignant est prévenu. */
    pleinEcranImpossible: actif && pleinEcranImpossible,
    entrerPleinEcran,
  }
}
