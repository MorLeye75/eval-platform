import { useState } from "react"
import { Link, useNavigate } from "react-router-dom"
import { useQuery } from "@tanstack/react-query"
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { Button } from "@/components/ui/button"
import { Checkbox } from "@/components/ui/checkbox"
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select"
import { ChevronRight, FileText } from "lucide-react"
import type { StatutEvaluation } from "@/types"
import { CLE_PROMOTIONS, listerPromotions } from "@/lib/evaluationsEnseignant"
import {
  useBrouillon,
  validerInfos,
  effacerBrouillon,
  type InfosGeneralesForm,
} from "./brouillon"

// ============================================================
// Étape 1 / 3 — Informations générales de l'évaluation
// Les données sont conservées dans le brouillon (voir brouillon.ts)
// et envoyées en une seule fois au backend depuis la prévisualisation.
// ============================================================

// ──────────────────────────────────────────────────────────
//  Stepper partagé (réutilisé dans les 2 étapes)
// ──────────────────────────────────────────────────────────

export function CreationStepper({ step }: { step: 1 | 2 | 3 }) {
  const steps = [
    { n: 1, label: "Informations générales" },
    { n: 2, label: "Questions"              },
    { n: 3, label: "Prévisualisation"       },
  ]
  return (
    <div className="flex items-center gap-0">
      {steps.map((s, i) => (
        <div key={s.n} className="flex items-center">
          <div className="flex items-center gap-2">
            <div
              className={[
                "flex size-7 items-center justify-center rounded-full text-xs font-bold",
                step >= s.n
                  ? "bg-primary text-primary-foreground"
                  : "bg-muted text-muted-foreground",
              ].join(" ")}
            >
              {s.n}
            </div>
            {/* Sur téléphone, seul le libellé de l'étape en cours est affiché (les autres gardent leur numéro) */}
            <span
              className={[
                "text-sm font-medium",
                step === s.n ? "text-foreground" : "hidden text-muted-foreground sm:inline",
              ].join(" ")}
            >
              {s.label}
            </span>
          </div>
          {i < steps.length - 1 && (
            <ChevronRight className="mx-3 size-4 text-muted-foreground" />
          )}
        </div>
      ))}
    </div>
  )
}

// ──────────────────────────────────────────────────────────
//  Composant principal
// ──────────────────────────────────────────────────────────

export default function InfosGenerales() {
  const navigate = useNavigate()
  const { brouillon, setBrouillon, estEdition, chargement, evaluationIntrouvable, erreurChargement, nonModifiable, chemin } = useBrouillon()
  const form = brouillon.infos
  const promotions = useQuery({ queryKey: CLE_PROMOTIONS, queryFn: listerPromotions, staleTime: 5 * 60_000 })
  const [errors, setErrors] = useState<Partial<Record<keyof InfosGeneralesForm, string>>>({})

  function set<K extends keyof InfosGeneralesForm>(key: K, val: InfosGeneralesForm[K]) {
    setBrouillon((b) => ({ ...b, infos: { ...b.infos, [key]: val } }))
    setErrors((e) => ({ ...e, [key]: undefined }))
  }

  function basculerPromotion(id: number, cochee: boolean) {
    const ids = cochee ? [...form.promotionIds, id] : form.promotionIds.filter((p) => p !== id)
    set("promotionIds", ids)
  }

  function handleNext() {
    const newErrors = validerInfos(form)
    setErrors(newErrors)
    if (Object.keys(newErrors).length > 0) return
    navigate(chemin("questions"))
  }

  function handleAnnuler() {
    effacerBrouillon()
    navigate("/enseignant/evaluations")
  }

  if (chargement) {
    return (
      <div role="status" className="mx-auto max-w-2xl py-10 text-center text-sm text-muted-foreground">
        Chargement de l'évaluation…
      </div>
    )
  }

  if (erreurChargement) {
    return (
      <div className="mx-auto flex max-w-2xl flex-col items-center gap-4 py-10 text-center">
        <Card className="w-full rounded-2xl border-border/60 shadow-sm">
          <CardContent role="alert" className="py-10 text-sm text-destructive">
            Impossible de charger l'évaluation. Vérifiez votre connexion puis réessayez.
          </CardContent>
        </Card>
        <Button
          variant="outline"
          render={<Link to="/enseignant/evaluations">Retour aux évaluations</Link>}
        />
      </div>
    )
  }

  if (nonModifiable) {
    return (
      <div className="mx-auto flex max-w-2xl flex-col items-center gap-4 py-10 text-center">
        <Card className="w-full rounded-2xl border-border/60 shadow-sm">
          <CardContent className="py-10 text-sm text-muted-foreground">
            Seul un brouillon peut être modifié. Repassez l'évaluation en brouillon depuis la liste (possible tant
            qu'aucun étudiant n'a commencé).
          </CardContent>
        </Card>
        <Button
          variant="outline"
          render={<Link to="/enseignant/evaluations">Retour aux évaluations</Link>}
        />
      </div>
    )
  }

  if (evaluationIntrouvable) {
    return (
      <div className="mx-auto flex max-w-2xl flex-col items-center gap-4 py-10 text-center">
        <Card className="w-full rounded-2xl border-border/60 shadow-sm">
          <CardContent className="py-10 text-sm text-muted-foreground">
            Cette évaluation est introuvable.
          </CardContent>
        </Card>
        <Button
          variant="outline"
          render={<Link to="/enseignant/evaluations">Retour aux évaluations</Link>}
        />
      </div>
    )
  }

  return (
    <div className="mx-auto flex max-w-3xl flex-col gap-6">

      {/* En-tête + stepper */}
      <div>
        <h1 className="text-3xl font-extrabold tracking-tight">
          {estEdition ? "Modifier l'évaluation" : "Nouvelle évaluation"}
        </h1>
        <p className="mt-1 text-muted-foreground">Renseignez les informations générales.</p>
      </div>
      <CreationStepper step={1} />

      {/* Formulaire */}
      <Card className="rounded-2xl border-border/60 shadow-sm">
        <CardHeader className="pb-2">
          <CardTitle className="flex items-center gap-2 text-base font-bold">
            <FileText className="size-5 text-primary" />
            Informations générales
          </CardTitle>
        </CardHeader>
        <CardContent className="flex flex-col gap-5">

          {/* Titre */}
          <div className="flex flex-col gap-1.5">
            <Label htmlFor="evaluation-titre">Titre <span className="text-destructive">*</span></Label>
            <Input
              id="evaluation-titre"
              value={form.titre}
              onChange={(e) => set("titre", e.target.value)}
              placeholder="Ex : Algorithmique — exercice de code"
              className="rounded-xl"
            />
            {errors.titre && <p className="text-xs text-destructive">{errors.titre}</p>}
          </div>

          {/* Description */}
          <div className="flex flex-col gap-1.5">
            <Label>Description <span className="text-destructive">*</span></Label>
            <textarea
              aria-label="Description de l'évaluation"
              value={form.description}
              onChange={(e) => set("description", e.target.value)}
              placeholder="Consignes générales, objectifs de l'évaluation..."
              rows={4}
              className="w-full rounded-xl border border-border bg-background px-3 py-2.5 text-sm text-foreground outline-none placeholder:text-muted-foreground focus:border-primary resize-none"
            />
            {errors.description && <p className="text-xs text-destructive">{errors.description}</p>}
          </div>

          {/* Durée + Statut */}
          <div className="grid gap-4 md:grid-cols-2">
            <div className="flex flex-col gap-1.5">
              <Label htmlFor="evaluation-duree">Durée (minutes) <span className="text-destructive">*</span></Label>
              <Input
                id="evaluation-duree"
                type="number"
                min={5}
                value={form.duree}
                onChange={(e) => set("duree", Number(e.target.value))}
                className="rounded-xl"
              />
              {errors.duree && <p className="text-xs text-destructive">{errors.duree}</p>}
            </div>
            <div className="flex flex-col gap-1.5">
              <Label id="evaluation-statut-libelle">Statut initial</Label>
              <Select
                value={form.statut}
                onValueChange={(v) => set("statut", v as StatutEvaluation)}
              >
                <SelectTrigger className="rounded-xl" aria-labelledby="evaluation-statut-libelle">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  <SelectItem value="BROUILLON">Brouillon (non visible)</SelectItem>
                  <SelectItem value="PUBLIEE">Publier immédiatement</SelectItem>
                </SelectContent>
              </Select>
            </div>
          </div>

          {/* Promotions concernées */}
          <fieldset className="flex flex-col gap-2">
            <legend className="mb-1.5 text-sm font-medium">
              Promotions concernées <span className="text-destructive">*</span>
            </legend>
            {promotions.isPending && <p className="text-xs text-muted-foreground">Chargement des promotions…</p>}
            {promotions.isError && (
              <p role="alert" className="text-xs text-destructive">
                Impossible de charger les promotions.{" "}
                <button type="button" onClick={() => promotions.refetch()} className="underline">Réessayer</button>
              </p>
            )}
            <div className="grid gap-2 md:grid-cols-2">
              {promotions.data?.map((p) => (
                <label
                  key={p.id}
                  className="flex cursor-pointer items-center gap-3 rounded-xl border border-border/60 p-3 text-sm transition-colors hover:bg-muted/50"
                >
                  <Checkbox
                    checked={form.promotionIds.includes(p.id)}
                    onCheckedChange={(cochee) => basculerPromotion(p.id, cochee === true)}
                  />
                  <span className="min-w-0 flex-1">
                    <span className="font-semibold">{p.nom}</span>
                    <span className="block text-xs text-muted-foreground">
                      {p.annee} · {p.nbEtudiants} étudiant{p.nbEtudiants > 1 ? "s" : ""}
                    </span>
                  </span>
                </label>
              ))}
            </div>
            {errors.promotionIds && <p className="text-xs text-destructive">{errors.promotionIds}</p>}
          </fieldset>

          {/* Dates */}
          <div className="grid gap-4 md:grid-cols-2">
            <div className="flex flex-col gap-1.5">
              <Label htmlFor="evaluation-ouverture">Date d'ouverture <span className="text-destructive">*</span></Label>
              <Input
                id="evaluation-ouverture"
                type="datetime-local"
                value={form.dateOuverture}
                onChange={(e) => set("dateOuverture", e.target.value)}
                className="rounded-xl"
              />
              {errors.dateOuverture && <p className="text-xs text-destructive">{errors.dateOuverture}</p>}
            </div>
            <div className="flex flex-col gap-1.5">
              <Label htmlFor="evaluation-fermeture">Date de fermeture <span className="text-destructive">*</span></Label>
              <Input
                id="evaluation-fermeture"
                type="datetime-local"
                value={form.dateFermeture}
                onChange={(e) => set("dateFermeture", e.target.value)}
                className="rounded-xl"
              />
              {errors.dateFermeture && <p className="text-xs text-destructive">{errors.dateFermeture}</p>}
            </div>
          </div>

          {/* V2 : sujet propre à chaque copie */}
          <fieldset className="flex flex-col gap-2">
            <legend className="mb-1.5 text-sm font-medium">Sujet propre à chaque copie</legend>
            <label className="flex cursor-pointer items-start gap-3 rounded-xl border border-border/60 p-3 text-sm transition-colors hover:bg-muted/50">
              <Checkbox
                checked={!!form.melangerQuestions}
                onCheckedChange={(cochee) => set("melangerQuestions", cochee === true)}
              />
              <span className="font-semibold">Mélanger l'ordre des questions</span>
            </label>
            <label className="flex cursor-pointer items-start gap-3 rounded-xl border border-border/60 p-3 text-sm transition-colors hover:bg-muted/50">
              <Checkbox
                checked={!!form.melangerChoix}
                onCheckedChange={(cochee) => set("melangerChoix", cochee === true)}
              />
              <span className="font-semibold">Mélanger l'ordre des choix des QCM</span>
            </label>
            <div className="flex flex-col gap-1.5">
              <Label htmlFor="questions-tirees">Questions tirées par copie (facultatif)</Label>
              <Input
                id="questions-tirees"
                type="number"
                min={1}
                value={form.nombreQuestionsTirees ?? ""}
                onChange={(e) => set("nombreQuestionsTirees", e.target.value === "" ? null : Number(e.target.value))}
                placeholder="Toutes"
                className="w-32 rounded-xl"
              />
              <p className="text-xs text-muted-foreground">
                Chaque étudiant reçoit ce nombre de questions, tirées parmi toutes celles de l'évaluation. Elles doivent
                alors valoir le même nombre de points, pour un barème identique.
              </p>
            </div>
          </fieldset>

          {/* V2 : surveillance */}
          <fieldset className="flex flex-col gap-2">
            <legend className="mb-1.5 text-sm font-medium">Surveillance</legend>
            <label className="flex cursor-pointer items-start gap-3 rounded-xl border border-border/60 p-3 text-sm transition-colors hover:bg-muted/50">
              <Checkbox
                aria-label="Exiger le plein écran pendant l'épreuve"
                checked={!!form.pleinEcranExige}
                onCheckedChange={(cochee) => set("pleinEcranExige", cochee === true)}
              />
              <span className="min-w-0 flex-1">
                <span className="font-semibold">Exiger le plein écran pendant l'épreuve</span>
                <span className="block text-xs text-muted-foreground">
                  L'épreuve est masquée hors plein écran ; chaque sortie est signalée comme un changement d'onglet.
                  Les collages venus de l'extérieur, un second écran et l'ouverture de la copie ailleurs sont toujours signalés.
                </span>
              </span>
            </label>
          </fieldset>

        </CardContent>
      </Card>

      {/* Navigation */}
      <div className="flex justify-end gap-3">
        <Button variant="outline" className="rounded-xl" onClick={handleAnnuler}>
          Annuler
        </Button>
        <Button className="rounded-xl" onClick={handleNext}>
          Suivant — Questions <ChevronRight className="size-4" />
        </Button>
      </div>
    </div>
  )
}
