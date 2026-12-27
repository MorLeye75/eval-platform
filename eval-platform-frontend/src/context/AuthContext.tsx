import { createContext, useContext, useEffect, useState, type ReactNode } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { isAxiosError } from "axios"
import { api } from "@/lib/axios"
import { preparerSession, viderSession } from "@/lib/session"
import type { Role, Utilisateur } from "@/types"

export type { Role }

export interface User extends Partial<Utilisateur> {
  nom: string
  prenom: string
  email: string
  role: Role
  /** Mot de passe attribué par un administrateur : seul le profil est accessible tant qu'il n'est pas changé. */
  motDePasseProvisoire?: boolean
}

export interface AuthContextType {
  user: User | null
  isAuthenticated: boolean
  /** Vrai tant que /auth/me n'a pas confirmé s'il existe une session (cookie HttpOnly). */
  chargement: boolean
  login: (email: string, motDePasse: string) => Promise<User>
  logout: () => void
  /** Met à jour l'utilisateur connecté (contexte + localStorage), ex. après édition du profil. */
  updateUser: (patch: Partial<Pick<User, "nom" | "prenom" | "email" | "motDePasseProvisoire">>) => void
}

export const AuthContext = createContext<AuthContextType | undefined>(undefined)

/** Réponse de /auth/login ou /auth/me sans le jeton (le navigateur ne le voit pas : cookie HttpOnly). */
function sansJeton(donnees: User & { token?: string | null }): User {
  const utilisateur = { ...donnees }
  delete utilisateur.token
  return utilisateur
}

function utilisateurEnregistre(): User | null {
  try {
    const stored = localStorage.getItem("user")
    return stored ? JSON.parse(stored) : null
  } catch {
    localStorage.removeItem("user")
    return null
  }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient()
  const [user, setUser] = useState<User | null>(utilisateurEnregistre)
  const [chargement, setChargement] = useState(true)

  async function login(email: string, motDePasse: string): Promise<User> {
    const response = await api.post("/auth/login", { email, motDePasse })
    const userData = sansJeton(response.data)

    // Poste partagé : la session d'un autre compte encore présente est effacée, et le cache repart à zéro
    preparerSession(userData.email ?? email)
    queryClient.clear()
    localStorage.removeItem("token")
    localStorage.setItem("user", JSON.stringify(userData))
    setUser(userData)
    return userData
  }

  // Le cookie HttpOnly n'est pas lisible : la session est toujours revalidée par le serveur au démarrage.
  // Jeton refusé (401) : pas de redirection ici, les pages publiques restent affichées. Réseau absent : le cache est gardé.
  useEffect(() => {
    let annule = false
    api
      .get("/auth/me")
      .then(({ data }) => {
        if (annule) return
        const utilisateur = sansJeton(data)
        localStorage.setItem("user", JSON.stringify(utilisateur))
        setUser(utilisateur)
      })
      .catch((err) => {
        if (annule) return
        // Seul un refus explicite du serveur (401/403) invalide la session ; hors ligne ou erreur 5xx, on garde le cache
        const statut = isAxiosError(err) ? err.response?.status : undefined
        if (statut === 401 || statut === 403) {
          localStorage.removeItem("user")
          localStorage.removeItem("token")
          setUser(null)
        }
      })
      .finally(() => {
        if (!annule) setChargement(false)
      })
    return () => {
      annule = true
    }
  }, [])

  /**
   * Déconnexion volontaire (poste partagé) : cookie, utilisateur, brouillon d'évaluation, réponses locales
   * des copies et cache des requêtes (copies, évaluations…) sont effacés.
   */
  function logout() {
    // Révocation côté serveur (DS-14) : le cookie part avec la requête. Sans attendre la
    // réponse : hors ligne, la session locale est vidée quand même (le jeton expirera de lui-même)
    api.post("/auth/logout").catch(() => {})
    viderSession()
    queryClient.clear()
    setUser(null)
  }

  function updateUser(patch: Partial<Pick<User, "nom" | "prenom" | "email" | "motDePasseProvisoire">>) {
    setUser((current) => {
      if (!current) return current
      const next = { ...current, ...patch }
      localStorage.setItem("user", JSON.stringify(next))
      return next
    })
  }

  return (
    <AuthContext.Provider value={{ user, isAuthenticated: !!user, chargement, login, logout, updateUser }}>
      {children}
    </AuthContext.Provider>
  )
}

/** Comme useAuth, sans erreur hors fournisseur (pages utilisables aussi seules, dans les tests). */
export function useAuthOptionnel() {
  return useContext(AuthContext)
}

export function useAuth() {
  const context = useContext(AuthContext)
  if (!context) throw new Error("useAuth doit être utilisé dans un AuthProvider")
  return context
}
