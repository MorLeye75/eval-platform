import { useState } from "react"
import { Link } from "react-router-dom"
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query"
import { CheckCircle2, MessageSquareWarning, XCircle } from "lucide-react"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Tabs, TabsList, TabsTrigger } from "@/components/ui/tabs"
import { CLE_CORRECTIONS_IA, CLE_NOTES_MANUELLES, lireNoteSaisie } from "@/lib/correctionsIA"
import { cleCopie } from "@/lib/copiesEnseignant"
import { cleResultats, cleStatistiques } from "@/lib/statistiquesEnseignant"
import { messageErreur } from "@/lib/passation"
import {
  CLE_RECLAMATIONS_RECUES,
  REPONSE_MAX,
  accepterReclamation,
  reclamationsRecues,
  rejeterReclamation,
  type ReclamationApi,
} from "@/lib/reclamations"

// V2.1 — Réclamations reçues. Accepter revoit la note (même trace qu'une révision, l'étudiant est prévenu) ; rejeter
// exige une réponse, la note est maintenue et l'étudiant la lit dans ses résultats.

const nombre = (n: number) => n.toLocaleString("fr-FR", { maximumFractionDigits: 2 })
const date = (iso: string) => new Date(iso).toLocaleString("fr-FR", { dateStyle: "short", timeStyle: "short" })

export default function ReclamationsEnseignant() {
  const [onglet, setOnglet] = useState("EN_ATTENTE")
  const requete = useQuery({ queryKey: CLE_RECLAMATIONS_RECUES, queryFn: reclamationsRecues })
  const toutes = requete.data ?? []
  const enAttente = toutes.filter((r) => r.statut === "EN_ATTENTE")
  const traitees = toutes.filter((r) => r.statut !== "EN_ATTENTE")
  const affichees = onglet === "EN_ATTENTE" ? enAttente : traitees

  return (
    <div className="mx-auto flex w-full max-w-4xl flex-col gap-5">
      <header>
        <h1 className="flex items-center gap-2 text-2xl font-extrabold tracking-tight">
          <MessageSquareWarning className="size-6 text-primary" aria-hidden /> Réclamations
        </h1>
        <p className="mt-1 text-sm text-muted-foreground">
          Chaque réclamation porte sur une question précise. Accepter revoit la note, avec la même trace qu'une révision ;
          rejeter demande une réponse, que l'étudiant lit dans ses résultats.
        </p>
      </header>

      <Tabs value={onglet} onValueChange={setOnglet}>
        <TabsList className="rounded-xl">
          <TabsTrigger value="EN_ATTENTE">En attente ({enAttente.length})</TabsTrigger>
          <TabsTrigger value="TRAITEES">Traitées ({traitees.length})</TabsTrigger>
        </TabsList>
      </Tabs>

      {requete.isError ? (
        <p role="alert" className="text-sm text-destructive">{messageErreur(requete.error, "Impossible de charger les réclamations.")}</p>
      ) : requete.isLoading ? (
        <p className="text-sm text-muted-foreground">Chargement…</p>
      ) : affichees.length === 0 ? (
        <p className="rounded-2xl border border-dashed border-border py-12 text-center text-sm text-muted-foreground">
          {onglet === "EN_ATTENTE" ? "Aucune réclamation en attente." : "Aucune réclamation traitée."}
        </p>
      ) : (
        <div className="flex flex-col gap-3">
          {affichees.map((r) => <CarteReclamation key={r.id} r={r} />)}
        </div>
      )}
    </div>
  )
}

function CarteReclamation({ r }: { r: ReclamationApi }) {
  const idTitre = `reclamation-${r.id}`
  return (
    <article aria-labelledby={idTitre} className="flex flex-col gap-3 rounded-2xl border border-border bg-card p-4">
      <div className="flex flex-wrap items-center gap-2">
        <h2 id={idTitre} className="min-w-0 flex-1 font-semibold break-words">
          {r.etudiant} · {r.evaluation} · question {r.numeroQuestion ?? "?"}
        </h2>
        <StatutBadge r={r} />
      </div>
      <p className="text-xs text-muted-foreground">Déposée le {date(r.deposeeLe)}</p>
      <div>
        <p className="mb-1 text-xs font-semibold uppercase tracking-wider text-muted-foreground">Question</p>
        <p className="text-sm whitespace-pre-wrap break-words">{r.question}</p>
      </div>
      <div>
        <p className="mb-1 text-xs font-semibold uppercase tracking-wider text-muted-foreground">Réponse de l'étudiant</p>
        <div className="max-h-60 overflow-auto whitespace-pre-wrap break-words rounded-xl border border-border bg-muted/30 px-3 py-2 text-sm">
          {r.reponse?.trim() ? r.reponse : "Aucune réponse."}
        </div>
      </div>
      <p className="text-sm">Note actuelle : {nombre(r.noteActuelle ?? r.noteAvant)} / {nombre(r.pointsMax)}</p>
      <div>
        <p className="mb-1 text-xs font-semibold uppercase tracking-wider text-muted-foreground">Réclamation</p>
        <blockquote className="border-l-2 border-primary/40 pl-3 text-sm whitespace-pre-wrap break-words">{r.motif}</blockquote>
      </div>
      <Link to={`/enseignant/copies/${r.soumissionId}`} className="self-start text-sm font-medium text-primary hover:underline">
        Ouvrir la copie
      </Link>
      {r.statut === "EN_ATTENTE" ? <Decision r={r} /> : r.reponseEnseignant && (
        <p className="rounded-xl bg-muted/40 px-3 py-2 text-sm break-words">Votre réponse : {r.reponseEnseignant}</p>
      )}
    </article>
  )
}

function StatutBadge({ r }: { r: ReclamationApi }) {
  if (r.statut === "EN_ATTENTE") {
    return <Badge variant="outline" className="rounded-full border-yellow-500/30 bg-yellow-500/10 text-yellow-800 dark:text-yellow-300">En attente</Badge>
  }
  if (r.statut === "ACCEPTEE") {
    return (
      <Badge variant="outline" className="rounded-full border-primary/30 bg-primary/10 text-primary">
        Acceptée · {nombre(r.noteAvant)} → {nombre(r.noteApres ?? r.noteAvant)}
      </Badge>
    )
  }
  return <Badge variant="outline" className="rounded-full border-border bg-muted text-muted-foreground">Rejetée</Badge>
}

function Decision({ r }: { r: ReclamationApi }) {
  const [note, setNote] = useState("")
  const [reponse, setReponse] = useState("")
  const [erreur, setErreur] = useState<string | null>(null)
  const client = useQueryClient()
  const decision = useMutation({
    mutationFn: (action: { type: "accepter"; note: number } | { type: "rejeter" }) =>
      action.type === "accepter" ? accepterReclamation(r.id, action.note, reponse) : rejeterReclamation(r.id, reponse),
    onSuccess: () => {
      setErreur(null)
      // Revue : la note revue se voit aussi dans la copie, les notes, les statistiques et les corrections
      for (const queryKey of [CLE_RECLAMATIONS_RECUES, cleCopie(r.soumissionId), cleResultats(r.evaluationId),
        cleStatistiques(r.evaluationId), CLE_CORRECTIONS_IA, CLE_NOTES_MANUELLES]) {
        void client.invalidateQueries({ queryKey })
      }
    },
    onError: (e) => setErreur(messageErreur(e, "La décision n'a pas pu être enregistrée.")),
  })

  function accepter() {
    const valeur = lireNoteSaisie(note, r.pointsMax)
    if (valeur === null) {
      setErreur(`Saisissez la nouvelle note, entre 0 et ${nombre(r.pointsMax)}.`)
      return
    }
    decision.mutate({ type: "accepter", note: valeur })
  }

  function rejeter() {
    if (!reponse.trim()) {
      setErreur("Expliquez à l'étudiant pourquoi la note est maintenue.")
      return
    }
    decision.mutate({ type: "rejeter" })
  }

  return (
    <div className="flex flex-col gap-2 rounded-xl border border-border bg-background p-3">
      <div className="flex flex-wrap items-center gap-2">
        <label htmlFor={`note-reclamation-${r.id}`} className="text-sm font-medium">Nouvelle note</label>
        <Input id={`note-reclamation-${r.id}`} inputMode="decimal" value={note} placeholder={nombre(r.noteActuelle ?? r.noteAvant)}
               onChange={(e) => { setNote(e.target.value); setErreur(null) }} className="w-24 rounded-lg" />
        <span className="text-sm text-muted-foreground">/ {nombre(r.pointsMax)}</span>
      </div>
      <label htmlFor={`reponse-reclamation-${r.id}`} className="text-sm font-medium">Réponse à l'étudiant</label>
      <textarea id={`reponse-reclamation-${r.id}`} value={reponse} maxLength={REPONSE_MAX} rows={2}
                onChange={(e) => { setReponse(e.target.value); setErreur(null) }}
                className="w-full resize-y rounded-lg border border-input bg-background px-3 py-2 text-sm" />
      <p className="text-xs text-muted-foreground">Facultative pour accepter, obligatoire pour rejeter.</p>
      {erreur && <p role="alert" className="text-sm text-destructive">{erreur}</p>}
      <div className="flex flex-wrap justify-end gap-2">
        <Button variant="outline" disabled={decision.isPending} onClick={rejeter}
                className="rounded-xl border-destructive/30 text-destructive hover:bg-destructive/10 hover:text-destructive">
          <XCircle className="size-4" aria-hidden /> Rejeter
        </Button>
        <Button disabled={decision.isPending} onClick={accepter} className="rounded-xl">
          <CheckCircle2 className="size-4" aria-hidden /> Accepter et revoir la note
        </Button>
      </div>
    </div>
  )
}
