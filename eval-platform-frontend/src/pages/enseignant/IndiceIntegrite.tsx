import { Link } from "react-router-dom"
import { Badge } from "@/components/ui/badge"
import {
  LIBELLES_CATEGORIE,
  LIBELLES_NIVEAU,
  type IndiceCopieApi,
  type NiveauIntegrite,
} from "@/lib/integrite"

// V2.1 — Éléments partagés de l'indice d'intégrité : niveau et motifs datés, avec leur poids.

const STYLE_NIVEAU: Record<NiveauIntegrite, string> = {
  RIEN_A_SIGNALER: "bg-muted text-muted-foreground border-border",
  A_REGARDER: "bg-yellow-500/10 text-yellow-800 border-yellow-500/30 dark:text-yellow-300",
  A_EXAMINER: "bg-destructive/10 text-destructive border-destructive/30",
}

const dateMotif = (iso: string) => new Date(iso).toLocaleString("fr-FR", { dateStyle: "short", timeStyle: "short" })

export function BadgeNiveau({ niveau }: { niveau: NiveauIntegrite }) {
  return (
    <Badge variant="outline" className={`rounded-full text-[11px] font-semibold ${STYLE_NIVEAU[niveau]}`}>
      {LIBELLES_NIVEAU[niveau]}
    </Badge>
  )
}

/** Motifs d'une copie, dans l'ordre : alertes datées de l'épreuve, puis ressemblances avec d'autres copies. */
export function MotifsIntegrite({ indice }: { indice: IndiceCopieApi }) {
  if (indice.motifs.length === 0) {
    return <p className="text-sm text-muted-foreground">Aucune alerte pendant l'épreuve, aucune ressemblance notable.</p>
  }
  return (
    <ul className="flex flex-col gap-2">
      {indice.motifs.map((m, i) => (
        <li key={i} className="flex gap-3 rounded-xl border border-border bg-background px-3 py-2 text-sm">
          <span className="w-8 shrink-0 text-right font-semibold tabular-nums" title="Poids dans l'indice">
            +{m.poids}
          </span>
          <span className="min-w-0 flex-1">
            <span className="block text-xs font-semibold text-muted-foreground">
              {LIBELLES_CATEGORIE[m.categorie] ?? m.categorie}
              {m.date && <span className="font-normal"> · {dateMotif(m.date)}</span>}
            </span>
            <span className="block break-words">{m.description}</span>
            {m.poids === 0 && (
              <span className="block text-xs text-muted-foreground">Déjà compté : au-delà de 3 collages, les suivants n'ajoutent rien.</span>
            )}
            {m.autreCopie !== null && (
              <Link to={`/enseignant/copies/${m.autreCopie}`} className="text-xs font-medium text-primary underline-offset-2 hover:underline">
                Ouvrir la copie comparée
              </Link>
            )}
          </span>
        </li>
      ))}
    </ul>
  )
}

/** Règle de calcul, affichée telle quelle : l'enseignant sait d'où vient chaque niveau. */
export function RegleIndice() {
  return (
    <details className="rounded-xl border border-border bg-card px-4 py-3 text-sm">
      <summary className="cursor-pointer font-medium">Comment le niveau est calculé</summary>
      <ul className="mt-2 list-disc space-y-1 pl-5 text-muted-foreground">
        <li>Chaque alerte de l'épreuve compte 1 point : sorties de l'épreuve (2 au-delà du seuil élevé), collage venu de
          l'extérieur (3 au plus), second écran, copie ouverte ailleurs, remise tardive.</li>
        <li>Une ressemblance forte avec une autre copie compte 3 points, une ressemblance notable 1 point.</li>
        <li>0 point : rien à signaler ; 1 ou 2 : à regarder ; 3 et plus : à examiner.</li>
        <li>Beaucoup de ces signes ont une explication honnête (coupure réseau, second écran déjà branché, révision
          commune) : le niveau dit où regarder, jamais ce qu'il faut décider.</li>
      </ul>
    </details>
  )
}
