import { lazy, Suspense } from "react"
import { BrowserRouter, Routes, Route, Navigate, useParams } from "react-router-dom"
import { ProtectedRoute } from "./ProtectedRoute"
import { useAuth } from "@/context/AuthContext"
import { accueilPour } from "@/lib/roles"
import { PageLoader } from "@/components/PageLoader"
import { EtudiantLayout } from "@/layouts/EtudiantLayout"
import { ExamenLayout } from "@/layouts/ExamenLayout"
import { EnseignantLayout } from "@/layouts/EnseignantLayout"
import { AdminLayout } from "@/layouts/AdminLayout"

// Lazy-loaded pages to enable code splitting and reduce initial bundle size
const LoginPage = lazy(() => import("@/pages/LoginPage"))
const ForgotPasswordPage = lazy(() => import("@/pages/ForgotPasswordPage"))
const ResetPasswordPage = lazy(() => import("@/pages/ResetPasswordPage"))

// Étudiant
const DashboardEtudiant = lazy(() => import("@/pages/etudiant/DashboardEtudiant"))
const ListeEvaluations = lazy(() => import("@/pages/etudiant/ListeEvaluations"))
const DetailEvaluation = lazy(() => import("@/pages/etudiant/DetailEvaluation"))
const ResultatsDetail = lazy(() => import("@/pages/etudiant/ResultatsDetail"))
const TableauBordPerformance = lazy(() => import("@/pages/etudiant/TableauBordPerformance"))

// Passation
const PassationEpreuve = lazy(() => import("@/pages/etudiant/passation/PassationEpreuve"))
const PassationQuiz = lazy(() => import("@/pages/etudiant/passation/PassationQuiz"))
const ConfirmationSoumission = lazy(() => import("@/pages/etudiant/passation/ConfirmationSoumission"))
const ExpirationScreen = lazy(() => import("@/pages/etudiant/passation/ExpirationScreen"))

// Enseignant
const DashboardEnseignant = lazy(() => import("@/pages/enseignant/DashboardEnseignant"))
const ListeEvaluationsEnseignant = lazy(() => import("@/pages/enseignant/ListeEvaluationsEnseignant"))
const InfosGenerales = lazy(() => import("@/pages/enseignant/creation/InfosGenerales"))
const BuilderQuestions = lazy(() => import("@/pages/enseignant/creation/BuilderQuestions"))
const Previsualisation = lazy(() => import("@/pages/enseignant/creation/Previsualisation"))
const TiersTemps = lazy(() => import("@/pages/enseignant/TiersTemps"))
const SupervisionTempsReel = lazy(() => import("@/pages/enseignant/SupervisionTempsReel"))
const ValidationIA = lazy(() => import("@/pages/enseignant/ValidationIA"))
const StatistiquesEvaluation = lazy(() => import("@/pages/enseignant/StatistiquesEvaluation"))
const ComparaisonEvaluations = lazy(() => import("@/pages/enseignant/ComparaisonEvaluations"))
const PublicationResultats = lazy(() => import("@/pages/enseignant/PublicationResultats"))
const ExportResultats = lazy(() => import("@/pages/enseignant/ExportResultats"))
const CopieEnseignant = lazy(() => import("@/pages/enseignant/CopieEnseignant"))
const IntegriteCopies = lazy(() => import("@/pages/enseignant/IntegriteCopies"))
const ReclamationsEnseignant = lazy(() => import("@/pages/enseignant/ReclamationsEnseignant"))

// Partagé
const NotificationsPage = lazy(() => import("@/pages/NotificationsPage"))
const ProfilePage = lazy(() => import("@/pages/ProfilePage"))

// Admin
const DashboardAdmin = lazy(() => import("@/pages/admin/DashboardAdmin"))
const GestionComptes = lazy(() => import("@/pages/admin/GestionComptes"))
const SupervisionGlobale = lazy(() => import("@/pages/admin/SupervisionGlobale"))
const StatistiquesGlobales = lazy(() => import("@/pages/admin/StatistiquesGlobales"))
const ParametresSysteme = lazy(() => import("@/pages/admin/ParametresSysteme"))

function IndexRedirect() {
  const { user, isAuthenticated, chargement } = useAuth()
  if (chargement) return <PageLoader />
  if (!isAuthenticated || !user) return <Navigate to="/login" replace />
  return <Navigate to={accueilPour(user.role)} replace />
}

/** Anciennes adresses par type d'épreuve (/qcm, /ouverte, /code) : toutes passent par l'écran unique. */
function RedirectionEpreuve() {
  const { id } = useParams<{ id: string }>()
  return <Navigate to={`/examen/${id}/epreuve`} replace />
}

export function AppRouter() {
  return (
    <BrowserRouter>
      <Suspense fallback={<PageLoader />}>
        <Routes>
          {/* Routes publiques */}
          <Route path="/login" element={<LoginPage />} />
          <Route path="/forgot-password" element={<ForgotPasswordPage />} />
          <Route path="/reset-password" element={<ResetPasswordPage />} />
          <Route path="/reset-password/:token" element={<ResetPasswordPage />} />

          {/* Espace étudiant — navigation normale avec sidebar */}
          <Route
            path="/etudiant"
            element={
              <ProtectedRoute allowedRoles={["ETUDIANT"]}>
                <EtudiantLayout />
              </ProtectedRoute>
            }
          >
            <Route index element={<Navigate to="/etudiant/dashboard" replace />} />
            <Route path="dashboard" element={<DashboardEtudiant />} />
            <Route path="evaluations" element={<ListeEvaluations />} />
            <Route path="evaluations/:id" element={<DetailEvaluation />} />
            <Route path="resultats/:id" element={<ResultatsDetail />} />
            <Route path="performances" element={<TableauBordPerformance />} />
            <Route path="notifications" element={<NotificationsPage />} />
            <Route path="profil" element={<ProfilePage />} />
          </Route>

          {/* Mode examen — interface épurée sans navigation latérale */}
          <Route
            path="/examen"
            element={
              <ProtectedRoute allowedRoles={["ETUDIANT"]}>
                <ExamenLayout />
              </ProtectedRoute>
            }
          >
            {/* Écran unique (QCM, ouvertes, code ou mélange) ; anciennes adresses redirigées */}
            <Route path=":id/epreuve" element={<PassationEpreuve />} />
            <Route path=":id/qcm" element={<RedirectionEpreuve />} />
            <Route path=":id/ouverte" element={<RedirectionEpreuve />} />
            <Route path=":id/code" element={<RedirectionEpreuve />} />
            <Route path=":id/quiz" element={<PassationQuiz />} />
            <Route path=":id/confirmation" element={<ConfirmationSoumission />} />
            <Route path=":id/expiration" element={<ExpirationScreen />} />
          </Route>

          {/* Espace enseignant */}
          <Route
            path="/enseignant"
            element={
              <ProtectedRoute allowedRoles={["ENSEIGNANT"]}>
                <EnseignantLayout />
              </ProtectedRoute>
            }
          >
            <Route index element={<DashboardEnseignant />} />
            <Route path="evaluations" element={<ListeEvaluationsEnseignant />} />
            <Route path="evaluations/creation" element={<InfosGenerales />} />
            <Route path="evaluations/creation/questions" element={<BuilderQuestions />} />
            <Route path="evaluations/creation/previsualisation" element={<Previsualisation />} />
            {/* Édition : même assistant, pré-rempli depuis l'évaluation :id */}
            <Route path="evaluations/:id/edition" element={<InfosGenerales />} />
            <Route path="evaluations/:id/edition/questions" element={<BuilderQuestions />} />
            <Route path="evaluations/:id/edition/previsualisation" element={<Previsualisation />} />
            <Route path="evaluations/:id/tiers-temps" element={<TiersTemps />} />
            <Route path="evaluations/:id/integrite" element={<IntegriteCopies />} />
            <Route path="supervision/:id?" element={<SupervisionTempsReel />} />
            <Route path="validation-ia" element={<ValidationIA />} />
            <Route path="reclamations" element={<ReclamationsEnseignant />} />
            <Route path="statistiques/:id?" element={<StatistiquesEvaluation />} />
            <Route path="comparaison" element={<ComparaisonEvaluations />} />
            <Route path="publication" element={<PublicationResultats />} />
            <Route path="export" element={<ExportResultats />} />
            <Route path="copies/:id" element={<CopieEnseignant />} />
            <Route path="notifications" element={<NotificationsPage />} />
            <Route path="profil" element={<ProfilePage />} />
          </Route>

          {/* Espace admin */}
          <Route
            path="/admin"
            element={
              <ProtectedRoute allowedRoles={["ADMIN"]}>
                <AdminLayout />
              </ProtectedRoute>
            }
          >
            <Route index element={<DashboardAdmin />} />
            <Route path="comptes" element={<GestionComptes />} />
            <Route path="supervision" element={<SupervisionGlobale />} />
            <Route path="statistiques" element={<StatistiquesGlobales />} />
            <Route path="parametres" element={<ParametresSysteme />} />
            <Route path="profil" element={<ProfilePage />} />
          </Route>

          {/* Par défaut → redirection intelligente selon statut et rôle */}
          <Route path="/" element={<IndexRedirect />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </Suspense>
    </BrowserRouter>
  )
}