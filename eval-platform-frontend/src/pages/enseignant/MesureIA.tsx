import { useState } from "react"
import { useQuery } from "@tanstack/react-query"
import { Gauge } from "lucide-react"
import { CLE_CORRECTIONS_IA, mesurerIA, type MesureIAApi } from "@/lib/correctionsIA"
import { messageErreur } from "@/lib/passation"

// V2.1 — Mesure de l'IA. Sur les propositions déjà décidées, la note retenue par l'enseignant est comparée à la note
// proposée : l'enseignant sait quand faire confiance à l'IA, et quelles questions méritent une grille plus précise.

/** Écart moyen au-delà duquel une question est signalée : le quart de son barème (même seuil que le serveur). */
const PART_ECART_IMPORTANT = 0.25
/** En dessous, l'écart moyen signé ne traduit pas de tendance nette. */
const BIAIS_NEGLIGEABLE = 0.1

const nombre = (n: number) => n.toLocaleString("fr-FR", { maximumFractionDigits: 2 })

function tendance(biais: number) {
  if (Math.abs(biais) < BIAIS_NEGLIGEABLE) return "Pas de tendance nette : l'IA ne note ni plus haut ni plus bas que vous."
  return biais > 0
    ? `L'IA note plus haut que vous de ${nombre(biais)} pt en moyenne.`
    : `L'IA note plus bas que vous de ${nombre(-biais)} pt en moyenne.`
}

function Indicateur({ valeur, libelle }: { valeur: string; libelle: string }) {
  return (
    <div className="rounded-xl border border-border bg-background px-3 py-2.5">
      <p className="text-xl font-bold">{valeur}</p>
      <p className="text-xs text-muted-foreground">{libelle}</p>
    </div>
  )
}

function Resultats({ m }: { m: MesureIAApi }) {
  if (m.decidees === 0 || m.tauxAcceptation === null || m.ecartMoyen === null || m.biais === null) {
    return (
      <p className="text-sm text-muted-foreground">
        Pas encore de proposition décidée : la mesure apparaîtra après vos premières validations
        {m.enAttente > 0 ? ` (${m.enAttente} en attente)` : ""}.
      </p>
    )
  }
  const aRevoir = m.questions.filter((q) => q.ecartMoyen > PART_ECART_IMPORTANT * q.pointsMax + 1e-9)
  return (
    <div className="flex flex-col gap-3">
      <div className="grid grid-cols-1 gap-2 sm:grid-cols-3">
        <Indicateur valeur={`${Math.round(m.tauxAcceptation * 100)} %`} libelle={`${m.accepteesTelles} sur ${m.decidees} acceptées telles quelles`} />
        <Indicateur valeur={`${nombre(m.ecartMoyen)} pt`} libelle="écart moyen avec votre note" />
        <Indicateur valeur={String(m.ecartsImportants)} libelle="écarts de plus du quart du barème" />
      </div>
      <p className="text-sm">{tendance(m.biais)}</p>
      {aRevoir.length > 0 && (
        <div className="rounded-xl border border-yellow-500/30 bg-yellow-500/5 px-4 py-3">
          <p className="text-sm font-medium">Questions où l'IA s'écarte le plus de vos notes</p>
          <ul className="mt-2 flex flex-col gap-2">
            {aRevoir.map((q) => (
              <li key={q.questionId} className="text-sm">
                <span className="font-medium break-words">{q.enonce}</span>
                <span className="block text-xs text-muted-foreground">
                  {q.evaluation} · écart moyen {nombre(q.ecartMoyen)} sur {nombre(q.pointsMax)} pt ({q.decidees} réponse
                  {q.decidees > 1 ? "s" : ""}) : pensez à ajouter ou préciser la grille de correction de cette question.
                </span>
              </li>
            ))}
          </ul>
        </div>
      )}
    </div>
  )
}

export default function MesureIA({ evaluations }: { evaluations: { id: number; titre: string }[] }) {
  const [choix, setChoix] = useState("")
  const evaluationId = choix === "" ? undefined : Number(choix)
  const mesure = useQuery({
    // Sous la clé des corrections : chaque décision la relit
    queryKey: [...CLE_CORRECTIONS_IA, "mesure", evaluationId ?? "toutes"],
    queryFn: () => mesurerIA(evaluationId),
  })

  return (
    <section aria-labelledby="titre-mesure-ia" className="flex flex-col gap-3 rounded-2xl border border-border bg-card p-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 id="titre-mesure-ia" className="flex items-center gap-2 text-base font-semibold">
          <Gauge className="size-4 text-primary" aria-hidden="true" /> Fiabilité de l'IA
        </h2>
        <div className="flex min-w-0 items-center gap-2">
          <label htmlFor="mesure-evaluation" className="text-sm text-muted-foreground">Mesurer sur</label>
          <select
            id="mesure-evaluation"
            value={choix}
            onChange={(e) => setChoix(e.target.value)}
            className="h-9 min-w-0 max-w-full rounded-lg border border-input bg-background px-3 text-sm"
          >
            <option value="">Toutes mes évaluations</option>
            {evaluations.map((e) => <option key={e.id} value={e.id}>{e.titre}</option>)}
          </select>
        </div>
      </div>
      <p className="text-xs text-muted-foreground">
        Sur vos décisions : la note que vous avez retenue est comparée à celle que l'IA proposait.
      </p>
      {mesure.isError ? (
        <p role="alert" className="text-sm text-destructive">{messageErreur(mesure.error, "Impossible de calculer la mesure.")}</p>
      ) : mesure.data ? (
        <Resultats m={mesure.data} />
      ) : (
        <p className="text-sm text-muted-foreground">Chargement…</p>
      )}
    </section>
  )
}
