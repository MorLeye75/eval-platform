import { useState } from "react"
import { useMutation, useQueryClient } from "@tanstack/react-query"
import { MessageSquareWarning } from "lucide-react"
import { Button } from "@/components/ui/button"
import { messageErreur } from "@/lib/passation"
import { formatNote } from "@/lib/resultats"
import {
  MOTIF_MAX,
  MOTIF_MIN,
  cleMesReclamations,
  deposerReclamation,
  type ReclamationApi,
} from "@/lib/reclamations"

// V2.1 — Réclamation sur une question de la copie : une seule par question, la note ne change que si l'enseignant
// l'accepte. Le délai et les autres règles sont vérifiés par le serveur, dont le message est affiché tel quel.

const dateCourte = (iso: string) => new Date(iso).toLocaleDateString("fr-FR", { day: "numeric", month: "long" })

export default function ReclamationQuestion({ soumissionId, questionId, numero, reclamation }: {
  soumissionId: number
  questionId: number
  numero: number
  reclamation: ReclamationApi | undefined
}) {
  const [ouvert, setOuvert] = useState(false)
  const [motif, setMotif] = useState("")
  const [erreur, setErreur] = useState<string | null>(null)
  const client = useQueryClient()
  const depot = useMutation({
    mutationFn: () => deposerReclamation(soumissionId, questionId, motif.trim()),
    onSuccess: () => {
      setOuvert(false)
      setErreur(null)
      client.invalidateQueries({ queryKey: cleMesReclamations(soumissionId) })
    },
    onError: (e) => setErreur(messageErreur(e, "La réclamation n'a pas pu être envoyée.")),
  })

  if (reclamation) return <EtatReclamation r={reclamation} />

  if (!ouvert) {
    return (
      <Button variant="outline" size="sm" className="self-start rounded-xl" onClick={() => setOuvert(true)}
              aria-label={`Réclamer sur cette question (question ${numero})`}>
        <MessageSquareWarning className="size-4" aria-hidden /> Réclamer sur cette question
      </Button>
    )
  }

  const idChamp = `reclamation-${questionId}`
  return (
    <form
      className="flex flex-col gap-2 rounded-xl border border-border bg-muted/30 p-3"
      onSubmit={(e) => {
        e.preventDefault()
        if (motif.trim().length < MOTIF_MIN) {
          setErreur(`Expliquez votre réclamation en au moins ${MOTIF_MIN} caractères.`)
          return
        }
        depot.mutate()
      }}
    >
      <label htmlFor={idChamp} className="text-sm font-medium">Ce qui vous semble mal noté (question {numero})</label>
      <textarea
        id={idChamp}
        value={motif}
        maxLength={MOTIF_MAX}
        rows={3}
        onChange={(e) => { setMotif(e.target.value); setErreur(null) }}
        aria-invalid={erreur !== null}
        className="w-full resize-y rounded-lg border border-input bg-background px-3 py-2 text-sm"
      />
      <p className="text-xs text-muted-foreground">
        Une seule réclamation par question. L'enseignant vous répond ; la note ne change que s'il l'accepte.
      </p>
      {erreur && <p role="alert" className="text-sm text-destructive">{erreur}</p>}
      <div className="flex flex-wrap gap-2">
        <Button type="submit" size="sm" className="rounded-xl" disabled={depot.isPending}>Envoyer la réclamation</Button>
        <Button type="button" size="sm" variant="ghost" className="rounded-xl" onClick={() => { setOuvert(false); setErreur(null) }}>
          Annuler
        </Button>
      </div>
    </form>
  )
}

function EtatReclamation({ r }: { r: ReclamationApi }) {
  const texte = r.statut === "EN_ATTENTE"
    ? `Réclamation envoyée le ${dateCourte(r.deposeeLe)} : en attente de la réponse de l'enseignant.`
    : r.statut === "ACCEPTEE"
      ? `Réclamation acceptée : note revue de ${formatNote(r.noteAvant)} à ${formatNote(r.noteApres ?? r.noteAvant)}.`
      : "Réclamation rejetée : la note est maintenue."
  return (
    <div role="status" className="flex flex-col gap-1 rounded-xl border border-border bg-muted/40 p-3 text-sm">
      <p className="font-medium">{texte}</p>
      <p className="text-muted-foreground break-words">Votre réclamation : {r.motif}</p>
      {r.reponseEnseignant && <p className="break-words">Réponse de l'enseignant : {r.reponseEnseignant}</p>}
    </div>
  )
}
