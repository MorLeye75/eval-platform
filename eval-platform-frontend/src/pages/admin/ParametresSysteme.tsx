import { useState } from "react"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { History, Pencil } from "lucide-react"
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Textarea } from "@/components/ui/textarea"
import {
  CLE_CONFIGURATION,
  CLE_HISTORIQUE_PARAMETRES,
  configurationSysteme,
  historiqueParametres,
  modifierParametre,
  type ParametreApi,
  type SourceParametre,
} from "@/lib/adminVue"
import { messageErreur } from "@/lib/passation"

// ============================================================
// Configuration en vigueur (DS-18, section D) : ce que le serveur applique réellement. Chaque valeur vient du serveur et
// dit d'où elle vient. V2 : certains paramètres se modifient ici (motif obligatoire, historique) ; le reste (secrets,
// fournisseur d'IA, Judge0, durée des sessions) relève du déploiement. Aucun secret n'est exposé par l'API.
// ============================================================

const LIBELLE_SOURCE: Record<SourceParametre, string> = {
  CODE: "Fixé dans le code",
  DEPLOIEMENT: "Configuration du déploiement",
  ADMIN: "Choisi par un administrateur",
}

export default function ParametresSysteme() {
  const configuration = useQuery({ queryKey: CLE_CONFIGURATION, queryFn: configurationSysteme })

  return (
    <div className="mx-auto flex max-w-6xl flex-col gap-6">
      <div>
        <h1 className="text-3xl font-extrabold tracking-tight">Paramètres système</h1>
        <p className="mt-1 text-muted-foreground">Configuration réellement appliquée par la plateforme.</p>
      </div>

      <p className="rounded-xl bg-muted px-4 py-2.5 text-sm text-muted-foreground">
        Les paramètres marqués « Modifier » s'appliquent aussitôt, avec un motif gardé dans l'historique. Les autres se
        changent dans la configuration du serveur (variables d'environnement) ou demandent une nouvelle version.
      </p>

      {configuration.isPending && <p role="status" className="py-8 text-center text-sm text-muted-foreground">Chargement de la configuration…</p>}
      {configuration.isError && (
        <p role="alert" className="py-8 text-center text-sm text-destructive">
          {messageErreur(configuration.error, "Impossible de charger la configuration.")}{" "}
          <button type="button" onClick={() => configuration.refetch()} className="underline">Réessayer</button>
        </p>
      )}

      {configuration.isSuccess && (
        <div className="grid gap-4 md:grid-cols-2">
          {configuration.data.sections.map((section) => (
            <Card key={section.titre} className="rounded-2xl border-border/60 shadow-sm">
              <CardHeader className="pb-2">
                <CardTitle className="text-base font-bold">{section.titre}</CardTitle>
              </CardHeader>
              <CardContent>
                <dl className="flex flex-col divide-y divide-border">
                  {section.parametres.map((p) => <LigneParametre key={p.libelle} p={p} />)}
                </dl>
              </CardContent>
            </Card>
          ))}
        </div>
      )}

      <HistoriqueChangements />
    </div>
  )
}

function LigneParametre({ p }: { p: ParametreApi }) {
  const [edition, setEdition] = useState(false)
  return (
    <div data-parametre className="flex flex-col gap-1 py-3 first:pt-0 last:pb-0">
      <dt className="text-sm text-muted-foreground">{p.libelle}</dt>
      <dd className="flex flex-wrap items-center justify-between gap-2">
        <span className="text-sm font-semibold">{p.valeur}</span>
        <span className="flex items-center gap-2">
          <Badge variant="outline" className="rounded-full text-[11px] font-medium">{LIBELLE_SOURCE[p.source]}</Badge>
          {p.modifiable && p.cle && !edition && (
            <Button type="button" variant="ghost" size="sm" onClick={() => setEdition(true)} aria-label={`Modifier « ${p.libelle} »`}>
              <Pencil className="size-3.5" aria-hidden /> Modifier
            </Button>
          )}
        </span>
      </dd>
      {edition && p.cle && <FormulaireParametre p={p} fermer={() => setEdition(false)} />}
    </div>
  )
}

function FormulaireParametre({ p, fermer }: { p: ParametreApi; fermer: () => void }) {
  const client = useQueryClient()
  const [valeur, setValeur] = useState(String(p.nombre ?? ""))
  const [motif, setMotif] = useState("")
  const [erreur, setErreur] = useState<string | null>(null)
  const min = p.min ?? 0
  const max = p.max ?? Number.MAX_SAFE_INTEGER
  const idBase = `parametre-${p.cle}`

  const mutation = useMutation({
    mutationFn: (v: { valeur: number; motif: string }) => modifierParametre(p.cle as string, v.valeur, v.motif),
    onSuccess: () => {
      client.invalidateQueries({ queryKey: CLE_CONFIGURATION })
      client.invalidateQueries({ queryKey: CLE_HISTORIQUE_PARAMETRES })
      fermer()
    },
    onError: (e) => setErreur(messageErreur(e, "Le paramètre n'a pas pu être modifié.")),
  })

  function enregistrer(e: React.FormEvent) {
    e.preventDefault()
    const n = Number(valeur)
    if (valeur.trim() === "" || !Number.isInteger(n) || n < min || n > max) {
      setErreur(`Valeur entre ${min} et ${max}.`)
      return
    }
    if (motif.trim() === "") {
      setErreur("Le motif est obligatoire.")
      return
    }
    setErreur(null)
    mutation.mutate({ valeur: n, motif: motif.trim() })
  }

  return (
    <form onSubmit={enregistrer} className="mt-2 flex flex-col gap-2 rounded-xl bg-muted/50 p-3" noValidate>
      <label htmlFor={`${idBase}-valeur`} className="text-xs font-medium">Nouvelle valeur</label>
      <div className="flex items-center gap-2">
        <Input id={`${idBase}-valeur`} type="number" inputMode="numeric" min={min} max={max} step={1} value={valeur}
               onChange={(e) => setValeur(e.target.value)} className="w-28" />
        <span className="text-xs text-muted-foreground">{p.unite} (entre {min} et {max})</span>
      </div>
      <label htmlFor={`${idBase}-motif`} className="text-xs font-medium">Motif du changement</label>
      <Textarea id={`${idBase}-motif`} value={motif} maxLength={500} rows={2} onChange={(e) => setMotif(e.target.value)} />
      {erreur && <p role="alert" className="text-xs text-destructive">{erreur}</p>}
      <div className="flex gap-2">
        <Button type="submit" size="sm" disabled={mutation.isPending}>Enregistrer</Button>
        <Button type="button" size="sm" variant="ghost" onClick={fermer}>Annuler</Button>
      </div>
    </form>
  )
}

function HistoriqueChangements() {
  // Revue : l'historique se parcourt page par page (20 changements par page côté serveur)
  const [page, setPage] = useState(0)
  const historique = useQuery({
    queryKey: [...CLE_HISTORIQUE_PARAMETRES, page],
    queryFn: () => historiqueParametres(page),
    placeholderData: (precedent) => precedent,
  })
  const totalPages = historique.data?.totalPages ?? 0
  return (
    <Card className="rounded-2xl border-border/60 shadow-sm">
      <CardHeader className="pb-2">
        <CardTitle className="flex items-center gap-2 text-base font-bold">
          <History className="size-4" aria-hidden /> Historique des changements
        </CardTitle>
      </CardHeader>
      <CardContent>
        {historique.isPending && <p role="status" className="text-sm text-muted-foreground">Chargement de l'historique…</p>}
        {historique.isError && <p className="text-sm text-destructive">{messageErreur(historique.error, "Historique indisponible.")}</p>}
        {historique.isSuccess && historique.data.content.length === 0 && (
          <p className="text-sm text-muted-foreground">Aucun changement pour l'instant.</p>
        )}
        {historique.isSuccess && historique.data.content.length > 0 && (
          <ul aria-label="Historique des changements" className="flex flex-col divide-y divide-border">
            {historique.data.content.map((h, i) => (
              <li key={`${h.cle}-${h.modifieLe}-${i}`} className="flex flex-col gap-0.5 py-2.5 text-sm">
                <span><span className="font-semibold">{h.libelle}</span> : {h.ancienneValeur} → {h.nouvelleValeur}</span>
                <span className="text-muted-foreground">« {h.motif} » — {h.auteur}, le {dateHeure(h.modifieLe)}</span>
              </li>
            ))}
          </ul>
        )}
        {totalPages > 1 && (
          <div className="mt-2 flex flex-wrap items-center justify-between gap-2">
            <Button variant="outline" size="sm" className="rounded-xl" disabled={page === 0 || historique.isFetching}
                    onClick={() => setPage((p) => Math.max(0, p - 1))}>
              Plus récents
            </Button>
            <span className="text-xs text-muted-foreground">{`Page ${page + 1} sur ${totalPages}`}</span>
            <Button variant="outline" size="sm" className="rounded-xl" disabled={page >= totalPages - 1 || historique.isFetching}
                    onClick={() => setPage((p) => p + 1)}>
              Plus anciens
            </Button>
          </div>
        )}
      </CardContent>
    </Card>
  )
}

/** « 02/12/2026 à 09:30 », lu tel quel depuis le LocalDateTime du serveur (pas de fuseau ajouté). */
function dateHeure(iso: string) {
  const m = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})/.exec(iso)
  return m ? `${m[3]}/${m[2]}/${m[1]} à ${m[4]}:${m[5]}` : iso
}
