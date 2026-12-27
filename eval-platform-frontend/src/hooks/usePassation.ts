import { useState, useEffect, useRef } from "react"
import { useNavigate } from "react-router-dom"
import { useQuery, useQueryClient } from "@tanstack/react-query"
import { useExamTimer } from "@/hooks/useExamTimer"
import { useAntiCheat } from "@/hooks/useAntiCheat"
import { useSurveillance } from "@/hooks/useSurveillance"
import { useAutoSave, lireTampon, viderTampon } from "@/hooks/useAutoSave"
import {
  demarrerEpreuve,
  sauvegarderReponses,
  soumettreCopie,
  signalerChangementOnglet,
  signalerCollage,
  signalerEcranEtendu,
  signalerPleinEcranImpossible,
  estCopieVerrouillee,
  estSessionRemplacee,
  memesReponses,
  messageErreur,
} from "@/lib/passation"
import { cleTamponCopie } from "@/lib/session"
import type { CopieEnCours, QuestionExamen, ReponseItem } from "@/types"

interface UsePassationOptions<T> {
  evaluationId: string | undefined
  /** Réponses du formulaire reconstruites depuis la copie enregistrée sur le serveur. */
  depuisCopie: (questions: QuestionExamen[]) => T
  /** Réponses du formulaire converties pour PUT /soumissions/{id}/sauvegarder. */
  versReponses: (reponses: T) => ReponseItem[]
  /** Nombre de questions traitées (affiché sur l'écran de fin). */
  compterTraitees: (reponses: T) => number
}

type Fin = "confirmation" | "expiration"

/**
 * Passation d'une épreuve côté étudiant :
 * - démarre ou reprend la copie (questions, réponses déjà enregistrées, temps restant serveur) ;
 * - sauvegarde automatique toutes les 30 s (DS-02) ;
 * - soumission finale (DS-01), aussi déclenchée par la fin du chrono.
 */
export function usePassation<T>({
  evaluationId,
  depuisCopie,
  versReponses,
  compterTraitees,
}: UsePassationOptions<T>) {
  const navigate = useNavigate()
  const queryClient = useQueryClient()

  const {
    data: copie,
    isPending,
    error,
    refetch,
  } = useQuery({
    queryKey: ["passation", evaluationId],
    queryFn: () => demarrerEpreuve(evaluationId!),
    enabled: !!evaluationId,
    // Démarrer crée la copie : jamais de relance automatique, et rechargée à chaque visite
    staleTime: Infinity,
    gcTime: 0,
    retry: false,
    refetchOnWindowFocus: false,
  })

  const [reponses, setReponses] = useState<T>(() => depuisCopie([]))
  const [pret, setPret] = useState(false)
  const [soumissionEnCours, setSoumissionEnCours] = useState(false)
  const [erreurSoumission, setErreurSoumission] = useState<string | null>(null)
  const [avertissement, setAvertissement] = useState<string | null>(null)
  // V2 : copie reprise dans un autre onglet ou appareil ; cette page ne peut plus agir tant qu'on ne la reprend pas ici
  const [sessionRemplacee, setSessionRemplacee] = useState(false)
  const termine = useRef(false)
  // Refus du serveur déjà expliqué à l'étudiant : une nouvelle demande de remise part sans ces réponses
  const refusAnnonce = useRef(false)
  // Copie dont les réponses ont été chargées dans le formulaire (rechargée après un conflit de version)
  const copieInitialisee = useRef<typeof copie>(undefined)

  const cleTampon = copie ? cleTamponCopie(copie.id) : undefined
  const enCours = copie?.statut === "EN_COURS"
  const session = copie?.sessionPassation ?? null
  // Session jointe seulement si le serveur en a donné une (appels identiques à ceux d'avant la V2 sinon)
  const avecSession = session ? [session] : []

  const versReponsesRef = useRef(versReponses)
  const compterTraiteesRef = useRef(compterTraitees)
  const reponsesRef = useRef(reponses)
  useEffect(() => {
    versReponsesRef.current = versReponses
    compterTraiteesRef.current = compterTraitees
    reponsesRef.current = reponses
  })

  function quitter(fin: Fin, dateRemise: string | null = null) {
    if (termine.current) return
    termine.current = true
    if (cleTampon) viderTampon(cleTampon)
    navigate(`/examen/${evaluationId}/${fin}`, {
      replace: true,
      state: {
        titre: copie?.titreEvaluation,
        // Quiz : le navigateur ne connaît que la question en cours, pas les réponses aux questions passées
        ...(copie?.quiz
          ? {}
          : { traitees: compterTraiteesRef.current(reponsesRef.current), total: copie?.questions.length ?? 0 }),
        // Heure de remise du serveur (affichée à l'étudiant), pas celle du navigateur
        dateRemise,
      },
    })
  }

  const { tempsRestant, tempsRestantFormate, recaler } = useExamTimer({
    dureeSecondes: copie?.tempsRestantSecondes ?? 0,
    onExpire: () => void finDuChrono(),
    // Revue : arrêté dans un onglet remplacé, sinon sa fin relançait la copie et coupait la session active
    enabled: pret && enCours && !sessionRemplacee,
  })

  const { derniereSauvegarde, erreurSauvegarde, refusSauvegarde, sauvegarderMaintenant, marquerSauvegarde } =
    useAutoSave({
      data: reponses,
      onSave: async (donnees, versionAttendue) => {
        const r = await sauvegarderReponses(copie!.id, versReponsesRef.current(donnees), versionAttendue, ...avecSession)
        // Le serveur fait foi : tiers-temps accordé pendant l'épreuve, horloge du PC décalée
        if (typeof r.tempsRestantSecondes === "number") recaler(r.tempsRestantSecondes)
        return { dateSauvegarde: r.dateSauvegarde, version: r.versionReponses }
      },
      cleTampon,
      // DS-02 cas d'erreur : temps expiré ou copie verrouillée → l'édition est bloquée
      onVerrouillage: () => quitter("expiration"),
      // DS-02 conflit de version : la copie enregistrée ailleurs est rechargée, les réponses locales gardées de côté
      onConflit: () => {
        setAvertissement(
          "Votre copie a été modifiée depuis un autre onglet ou appareil : la version enregistrée a été rechargée."
        )
        refetch()
      },
      // V2 : copie reprise ailleurs : la saisie s'arrête ici, les réponses restent dans le tampon
      onSessionRemplacee: () => setSessionRemplacee(true),
      // Sauvegarde enregistrée dont la réponse s'est perdue (délai dépassé, coupure) : le 409 qui suit n'est pas
      // un conflit si le serveur contient l'un de ces envois. Relue par la reprise, qui ne modifie pas la copie.
      verifierEnvoiPerdu: async (envois) => {
        const serveur = await demarrerEpreuve(evaluationId!)
        if (serveur.statut !== "EN_COURS") return null
        const ids = new Set(serveur.questions.map((q) => q.id))
        const reponsesServeur = versReponsesRef.current(depuisCopie(serveur.questions))
        const index = envois.findIndex((e) => memesReponses(versReponsesRef.current(e), reponsesServeur, ids))
        return index < 0 ? null : { version: serveur.versionReponses, index }
      },
      enabled: pret && enCours && !sessionRemplacee,
    })

  // Refus levé (contenu corrigé et enregistré) : un nouveau refus sera de nouveau expliqué avant la remise
  useEffect(() => {
    if (refusSauvegarde === null) refusAnnonce.current = false
  }, [refusSauvegarde])

  // Réponses de départ : celles du serveur (source de vérité), ou le tampon local s'il reste des réponses
  // non confirmées saisies sur cette même version (coupure réseau puis rechargement de la page)
  useEffect(() => {
    if (!copie || copieInitialisee.current === copie) return
    copieInitialisee.current = copie
    const cle = cleTamponCopie(copie.id)
    // Copie remise : plus rien à synchroniser
    if (!enCours) viderTampon(cle)
    const serveur = depuisCopie(copie.questions)
    // Version du serveur plus récente que le tampon : vient-elle d'un envoi de ce navigateur resté sans réponse ?
    const ids = new Set(copie.questions.map((q) => q.id))
    const reponsesServeur = versReponsesRef.current(serveur)
    const estNotreEnvoi = (envoi: T) => memesReponses(versReponsesRef.current(envoi), reponsesServeur, ids)
    const tampon = enCours ? lireTampon<T>(cle, copie.versionReponses, estNotreEnvoi) : null
    setReponses(tampon ?? serveur)
    marquerSauvegarde(serveur, copie.versionReponses)
    setPret(true)
  }, [copie, enCours, depuisCopie, marquerSauvegarde])

  /**
   * Fin du chrono du navigateur : le serveur confirme avant la remise. Sans cela, un tiers-temps accordé depuis le
   * chargement de la page, ou une horloge du PC en avance, faisait remettre la copie avant l'heure.
   * Lecture par la reprise, qui ne modifie pas une copie dans les temps (et clôture une copie expirée).
   */
  async function finDuChrono() {
    if (!copie || termine.current || sessionRemplacee) return
    try {
      const serveur = await demarrerEpreuve(evaluationId!)
      if (serveur.statut === "EN_COURS" && serveur.tempsRestantSecondes > 0) {
        recaler(serveur.tempsRestantSecondes)
        return
      }
    } catch {
      // Serveur injoignable : remise quand même, il clôturera la copie à l'état de la dernière sauvegarde
    }
    await soumettre("expiration")
  }

  /** DS-01 : soumission de la copie (bouton « Soumettre » ou fin du chrono). */
  async function soumettre(fin: Fin = "confirmation") {
    if (!copie || termine.current || soumissionEnCours) return
    setSoumissionEnCours(true)
    setErreurSoumission(null)

    // Les modifications des dernières secondes partent avant que la copie soit figée
    const sauvegarde = await sauvegarderMaintenant()
    if (sauvegarde === "verrouillee") return
    if (sauvegarde === "session") {
      // L'autre session remettra la copie (ou le serveur la clôturera) ; ici, l'étudiant choisit de reprendre
      setSoumissionEnCours(false)
      return
    }
    if (sauvegarde === "conflit" && fin === "confirmation") {
      // La copie vient d'être rechargée : l'étudiant vérifie ses réponses avant de soumettre
      setErreurSoumission(
        "Votre copie a été modifiée ailleurs et vient d'être rechargée. Vérifiez vos réponses puis soumettez à nouveau."
      )
      setSoumissionEnCours(false)
      return
    }
    if (sauvegarde === "refusee" && fin === "confirmation" && !refusAnnonce.current) {
      // Le renvoyer ne servirait à rien ; bloquer la remise laisserait l'étudiant sans issue jusqu'à la fin du chrono
      refusAnnonce.current = true
      setErreurSoumission(
        "Le serveur a refusé vos dernières réponses (voir le message de sauvegarde). Corrigez-les, ou soumettez de nouveau pour remettre la copie sans elles."
      )
      setSoumissionEnCours(false)
      return
    }
    if (sauvegarde === "echec" && fin === "confirmation") {
      // Soumettre maintenant figerait la copie sans les dernières réponses, restées dans le tampon local
      setErreurSoumission(
        "Vos dernières réponses ne sont pas encore enregistrées. Vérifiez votre connexion puis réessayez."
      )
      setSoumissionEnCours(false)
      return
    }
    // Fin du chrono : soumission quoi qu'il arrive, seules les réponses déjà enregistrées sur le serveur sont garanties

    try {
      const dateRemise = await soumettreCopie(copie.id, ...avecSession)
      quitter(fin, dateRemise)
    } catch (err) {
      if (estSessionRemplacee(err)) {
        setSessionRemplacee(true)
        setSoumissionEnCours(false)
      } else if (estCopieVerrouillee(err)) {
        // DS-01 cas critique : temps dépassé au-delà de la marge, copie figée par le serveur
        quitter("expiration")
      } else if (fin === "expiration") {
        // Chrono terminé sans réseau : le serveur clôturera la copie à l'état de la dernière sauvegarde
        quitter("expiration")
      } else {
        setErreurSoumission(
          messageErreur(err, "La soumission a échoué. Vérifiez votre connexion et réessayez.")
        )
        setSoumissionEnCours(false)
      }
    }
  }

  const siSessionRemplacee = (err: unknown) => {
    if (estSessionRemplacee(err)) setSessionRemplacee(true)
  }

  // Anti-triche : compteur repris du serveur, chaque nouvelle sortie lui est signalée (il fait foi)
  const { changementsOnglet, setChangementsOnglet } = useAntiCheat({
    initialCount: copie?.nbChangementsOnglet ?? 0,
    // Revue : un onglet remplacé ne signale plus rien (ses sorties ne concernent pas la copie active)
    enabled: pret && enCours && !soumissionEnCours && !sessionRemplacee,
    onTabSwitch: () => {
      if (!copie) return
      signalerChangementOnglet(copie.id, session)
        .then(setChangementsOnglet)
        .catch(siSessionRemplacee)
    },
  })

  // V2 : plein écran exigé, collage venu de l'extérieur, écran étendu (indices pour l'enseignant)
  const surveillanceActive = pret && enCours && !soumissionEnCours && !sessionRemplacee
  const { pleinEcranRequis, pleinEcranImpossible, entrerPleinEcran } = useSurveillance({
    actif: surveillanceActive,
    pleinEcranExige: !!copie?.pleinEcranExige,
    seuilCollage: copie?.seuilCollage ?? 30,
    // Sortie du plein écran : comptée comme un changement d'onglet (même compteur, mêmes seuils d'alerte)
    onSortiePleinEcran: () => {
      if (!copie) return
      signalerChangementOnglet(copie.id, session).then(setChangementsOnglet).catch(siSessionRemplacee)
    },
    onCollageExterne: (longueur, questionId) => {
      if (copie) signalerCollage(copie.id, longueur, questionId, session).catch(siSessionRemplacee)
    },
    onEcranEtendu: () => {
      if (copie) signalerEcranEtendu(copie.id, session).catch(siSessionRemplacee)
    },
    onPleinEcranImpossible: () => {
      if (copie) signalerPleinEcranImpossible(copie.id, session).catch(siSessionRemplacee)
    },
  })

  let erreur: string | null = null
  if (!evaluationId) erreur = "Évaluation introuvable."
  else if (error) erreur = messageErreur(error, "Impossible de charger votre copie.")
  else if (copie && !enCours) erreur = "Votre copie a déjà été remise."

  return {
    copie,
    questions: copie?.questions ?? [],
    chargement: !!evaluationId && (isPending || (!!copie && enCours && !pret)),
    erreur,
    reponses,
    setReponses,
    tempsRestant,
    tempsRestantFormate,
    derniereSauvegarde,
    erreurSauvegarde,
    refusSauvegarde,
    soumettre,
    soumissionEnCours,
    erreurSoumission,
    avertissement,
    changementsOnglet,
    sauvegarderMaintenant,
    /** V2 : la copie a été reprise dans une autre session ; cette page est bloquée jusqu'à « Continuer ici ». */
    sessionRemplacee,
    /** V2 : reprend la copie dans cet onglet (l'autre session est coupée, l'enseignant en est averti). */
    reprendreIci: async () => {
      // Débloqué seulement une fois la copie reprise par le serveur (nouvelle session) : jamais avec l'ancienne
      const reprise = await refetch()
      if (reprise.data && !reprise.isError) setSessionRemplacee(false)
    },
    /** V2 : un refus SESSION_REMPLACEE reçu ailleurs (quiz : question suivante). */
    marquerSessionRemplacee: () => setSessionRemplacee(true),
    /** V2 : plein écran exigé et pas en plein écran : l'épreuve est masquée. */
    pleinEcranRequis,
    pleinEcranImpossible,
    entrerPleinEcran,
    pleinEcranExige: !!copie?.pleinEcranExige,
    /** Session de cet onglet, à joindre aux appels de la passation. */
    session,
    /** Remplace la copie par celle renvoyée par le serveur (quiz : question suivante). */
    // Le serveur ne renvoie la session qu'au démarrage : celle de l'onglet est gardée
    remplacerCopie: (nouvelle: CopieEnCours) => queryClient.setQueryData<CopieEnCours>(["passation", evaluationId],
      (ancienne) => ({ ...nouvelle, sessionPassation: nouvelle.sessionPassation ?? ancienne?.sessionPassation ?? null })),
  }
}
