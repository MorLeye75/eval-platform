import { useState } from "react"
import { Link, useParams } from "react-router-dom"
import { useQuery } from "@tanstack/react-query"
import { ArrowLeft, ChevronDown, ChevronUp, ShieldCheck } from "lucide-react"
import { Badge } from "@/components/ui/badge"
import {
  LIBELLES_NATURE,
  LIBELLES_NIVEAU,
  cleIntegrite,
  cleSimilarites,
  lireIntegrite,
  lireSimilarites,
  type IndiceCopieApi,
  type SimilaritesApi,
} from "@/lib/integrite"
import { messageErreur } from "@/lib/passation"
import { BadgeNiveau, MotifsIntegrite, RegleIndice } from "./IndiceIntegrite"

// V2.1 — Intégrité des copies d'une évaluation : indice expliqué de chaque copie, puis paires de copies qui se
// ressemblent. Des indices pour savoir quelles copies lire de près ; aucune sanction automatique.

export default function IntegriteCopies() {
  const evaluationId = Number(useParams().id)
  // Revue : une adresse sans identifiant valide n'interroge pas le serveur
  const idValide = Number.isInteger(evaluationId) && evaluationId > 0
  const integrite = useQuery({ queryKey: cleIntegrite(evaluationId), queryFn: () => lireIntegrite(evaluationId), enabled: idValide })
  const similarites = useQuery({ queryKey: cleSimilarites(evaluationId), queryFn: () => lireSimilarites(evaluationId), enabled: idValide })

  if (!idValide) return <p role="alert" className="text-sm text-destructive">Adresse d'évaluation invalide.</p>

  return (
    <div className="mx-auto flex w-full max-w-4xl flex-col gap-5">
      <Link to={`/enseignant/statistiques/${evaluationId}`}
            className="inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground">
        <ArrowLeft className="size-4" aria-hidden /> Statistiques de l'évaluation
      </Link>
      <header>
        <h1 className="flex items-center gap-2 text-2xl font-extrabold tracking-tight">
          <ShieldCheck className="size-6 text-primary" aria-hidden /> Intégrité des copies
        </h1>
        <p className="mt-1 text-sm text-muted-foreground">
          Ces indices aident à repérer les copies à lire de plus près. Aucune sanction n'est automatique et aucune note
          ne change : vous décidez, après avoir lu les copies et, si besoin, entendu l'étudiant.
        </p>
      </header>

      {integrite.isError ? (
        <p role="alert" className="text-sm text-destructive">{messageErreur(integrite.error, "Impossible de calculer l'indice d'intégrité.")}</p>
      ) : !integrite.data ? (
        <p className="text-sm text-muted-foreground">Analyse des copies…</p>
      ) : (
        <ListeIndices copies={integrite.data.copies} />
      )}

      <RegleIndice />

      <Similarites requete={similarites} />
    </div>
  )
}

function ListeIndices({ copies }: { copies: IndiceCopieApi[] }) {
  const [ouverte, setOuverte] = useState<number | null>(null)
  if (copies.length === 0) return <p className="text-sm text-muted-foreground">Aucune copie remise pour l'instant.</p>
  const nb = (niveau: IndiceCopieApi["niveau"]) => copies.filter((c) => c.niveau === niveau).length
  const signalees = copies.filter((c) => c.motifs.length > 0)
  const sans = copies.filter((c) => c.motifs.length === 0)

  return (
    <section aria-labelledby="titre-indices" className="flex flex-col gap-3">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 id="titre-indices" className="text-base font-semibold">Indice de chaque copie</h2>
        <p className="text-sm text-muted-foreground">
          {`${nb("A_EXAMINER")} à examiner · ${nb("A_REGARDER")} à regarder · ${nb("RIEN_A_SIGNALER")} sans signalement`}
        </p>
      </div>
      {signalees.map((c) => {
        const estOuverte = ouverte === c.soumissionId
        return (
          <div key={c.soumissionId} className="rounded-2xl border border-border bg-card">
            <button
              type="button"
              aria-expanded={estOuverte}
              onClick={() => setOuverte(estOuverte ? null : c.soumissionId)}
              className="flex w-full items-center gap-3 p-4 text-left"
            >
              <span className="min-w-0 flex-1 font-medium break-words">{c.etudiant}</span>
              <BadgeNiveau niveau={c.niveau} />
              <span className="text-xs text-muted-foreground tabular-nums">{c.points} pt{c.points > 1 ? "s" : ""}</span>
              {estOuverte ? <ChevronUp className="size-4 shrink-0" aria-hidden /> : <ChevronDown className="size-4 shrink-0" aria-hidden />}
            </button>
            {estOuverte && (
              <section aria-label={`Motifs : ${c.etudiant}`} className="flex flex-col gap-3 border-t border-border p-4">
                <MotifsIntegrite indice={c} />
                <Link to={`/enseignant/copies/${c.soumissionId}`} className="self-start text-sm font-medium text-primary hover:underline">
                  Ouvrir la copie de {c.etudiant}
                </Link>
              </section>
            )}
          </div>
        )
      })}
      {sans.length > 0 && (
        <p className="text-sm text-muted-foreground">
          {LIBELLES_NIVEAU.RIEN_A_SIGNALER} : {sans.map((c) => c.etudiant).join(", ")}.
        </p>
      )}
    </section>
  )
}

function Similarites({ requete }: { requete: { data?: SimilaritesApi; isError: boolean; error: unknown } }) {
  return (
    <section aria-labelledby="titre-similarites" className="flex flex-col gap-3">
      <div>
        <h2 id="titre-similarites" className="text-base font-semibold">Copies qui se ressemblent</h2>
        <p className="text-xs text-muted-foreground">
          Comparées sur le serveur, sans rien envoyer à l'extérieur : le code (noms de variables, commentaires et mise
          en page ignorés), les réponses rédigées, et les mauvaises réponses rares que deux copies auraient en commun aux
          QCM. Ce que plus de la moitié des copies ont en commun est ignoré.
        </p>
      </div>
      {requete.isError ? (
        <p role="alert" className="text-sm text-destructive">{messageErreur(requete.error, "Impossible de comparer les copies.")}</p>
      ) : !requete.data ? (
        <p className="text-sm text-muted-foreground">Comparaison des copies…</p>
      ) : requete.data.paires.length === 0 ? (
        <p className="text-sm text-muted-foreground">
          Aucune ressemblance notable entre les {requete.data.copiesComparees} copies remises.
        </p>
      ) : (
        <ul className="flex flex-col gap-2">
          {requete.data.paires.map((p, i) => (
            <li key={i} className="flex flex-col gap-1.5 rounded-xl border border-border bg-card px-4 py-3 text-sm">
              <div className="flex flex-wrap items-center gap-2">
                <span className="font-medium break-words">{p.etudiantA} et {p.etudiantB}</span>
                <Badge variant="outline" className="rounded-full text-[11px]">{LIBELLES_NATURE[p.nature]}</Badge>
                <Badge variant="outline" className={`rounded-full text-[11px] ${p.niveau === "FORTE"
                  ? "border-destructive/30 bg-destructive/10 text-destructive" : "border-yellow-500/30 bg-yellow-500/10 text-yellow-800 dark:text-yellow-300"}`}>
                  {p.niveau === "FORTE" ? "Forte" : "Notable"}
                </Badge>
                <span className="ml-auto font-semibold tabular-nums">{Math.round(p.score * 100)} %</span>
              </div>
              <p className="text-muted-foreground break-words">{p.explication}</p>
              <div className="flex flex-wrap gap-x-4 gap-y-1">
                <Link to={`/enseignant/copies/${p.copieA}`} className="text-xs font-medium text-primary hover:underline">
                  Ouvrir la copie de {p.etudiantA}
                </Link>
                <Link to={`/enseignant/copies/${p.copieB}`} className="text-xs font-medium text-primary hover:underline">
                  Ouvrir la copie de {p.etudiantB}
                </Link>
              </div>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}
