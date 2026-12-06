import type { ReactNode } from "react"
import { Maximize, MonitorSmartphone, ShieldCheck } from "lucide-react"
import { Button } from "@/components/ui/button"
import EtatPassation from "./EtatPassation"

interface CadreSurveillanceProps {
  sessionRemplacee: boolean
  reprendreIci: () => void
  pleinEcranRequis: boolean
  entrerPleinEcran: () => void
  pleinEcranExige: boolean
  /** Revue : plein écran exigé mais impossible sur cet appareil (l'épreuve s'affiche, l'enseignant est prévenu). */
  pleinEcranImpossible?: boolean
  children: ReactNode
}

/**
 * V2 — Cadre de l'épreuve surveillée. Masque l'épreuve quand cette page a perdu la copie (ouverte ailleurs) ou quand le
 * plein écran est exigé et quitté ; le chrono continue. Annonce aussi, en clair, ce qui est signalé à l'enseignant.
 */
export default function CadreSurveillance({
  sessionRemplacee,
  reprendreIci,
  pleinEcranRequis,
  entrerPleinEcran,
  pleinEcranExige,
  pleinEcranImpossible = false,
  children,
}: CadreSurveillanceProps) {
  if (sessionRemplacee) {
    return (
      <EtatPassation
        message="Cette copie a été ouverte dans un autre onglet ou sur un autre appareil : elle ne peut être modifiée que depuis un seul endroit à la fois. Vos réponses non enregistrées sont gardées sur cette page."
        retour={false}
        erreur
      >
        <Button size="lg" onClick={reprendreIci}>
          <MonitorSmartphone className="mr-1 size-4" aria-hidden />
          Continuer ici
        </Button>
        <p className="max-w-md text-xs text-muted-foreground">
          Continuer ici coupe l'autre onglet ou appareil. L'enseignant voit qu'il y a eu changement d'appareil.
        </p>
      </EtatPassation>
    )
  }
  return (
    <>
      {pleinEcranRequis && (
        <EtatPassation message="Cette épreuve se passe en plein écran. Le temps continue de s'écouler." retour={false}>
          <Button size="lg" onClick={entrerPleinEcran}>
            <Maximize className="mr-1 size-4" aria-hidden />
            Passer en plein écran
          </Button>
          <p className="max-w-md text-xs text-muted-foreground">
            Chaque sortie du plein écran est signalée à l'enseignant, comme un changement d'onglet.
          </p>
        </EtatPassation>
      )}
      {/* Revue : l'épreuve reste montée pendant la demande de plein écran (éditeur de code, chrono de la question) ;
          elle est seulement cachée, y compris des lecteurs d'écran */}
      <div hidden={pleinEcranRequis} aria-hidden={pleinEcranRequis || undefined}>
      {pleinEcranImpossible && (
        <p role="status" className="mx-auto mb-3 max-w-4xl rounded-xl border border-border bg-muted/40 px-3 py-2 text-xs">
          Cet appareil ne permet pas le plein écran demandé pour cette épreuve : vous composez normalement, et
          l'enseignant en est informé.
        </p>
      )}
      <p className="mx-auto mb-3 flex max-w-4xl items-start gap-2 px-1 text-xs text-muted-foreground">
        <ShieldCheck className="mt-0.5 size-3.5 shrink-0" aria-hidden />
        <span>
          Épreuve surveillée : changements d'onglet{pleinEcranExige ? ", sorties du plein écran" : ""}, textes collés
          depuis l'extérieur, second écran et ouverture de la copie ailleurs sont signalés à l'enseignant. Ce sont des
          indices : c'est lui qui décide.
        </span>
      </p>
      {children}
      </div>
    </>
  )
}
