// Test de charge de la passation : une promotion entière compose en même temps (voir README.md de ce dossier).
// Usage : node docs/tests-charge/test-charge.mjs [URL de l'API] [étudiants] [sauvegardes par étudiant] [intervalle ms] [étalement ms]
//   intervalle : temps entre deux envois au serveur (30 000 ms dans l'application) ; étalement : arrivée des étudiants
// Prérequis : backend lancé avec les comptes de démonstration (admin@ept.sn, prof@ept.sn), de préférence sur PostgreSQL.
const BASE = process.argv[2] ?? "http://localhost:8080/api"
const N = Number(process.argv[3] ?? 60)
const SAUVEGARDES = Number(process.argv[4] ?? 10)
const INTERVALLE = Number(process.argv[5] ?? 30000)
const ETALEMENT = Number(process.argv[6] ?? 60000)
const suffixe = Date.now().toString(36)
const mesures = {} // opération → durées en ms
const erreurs = {} // opération → nombre d'échecs

async function appel(jeton, methode, chemin, corps, session, operation) {
  const debut = performance.now()
  let statut = 0, donnees = null
  try {
    const r = await fetch(BASE + chemin, {
      method: methode,
      headers: { "Content-Type": "application/json", ...(jeton ? { Authorization: `Bearer ${jeton}` } : {}),
        ...(session ? { "X-Session-Passation": session } : {}) },
      body: corps === undefined ? undefined : JSON.stringify(corps),
    })
    statut = r.status
    const texte = await r.text()
    try { donnees = texte ? JSON.parse(texte) : null } catch { donnees = texte }
  } catch (e) { donnees = String(e) }
  const duree = performance.now() - debut
  if (operation) {
    ;(mesures[operation] ??= []).push(duree)
    if (statut < 200 || statut >= 300) erreurs[operation] = (erreurs[operation] ?? 0) + 1
  }
  return { statut, donnees }
}
const pause = (ms) => new Promise((ok) => setTimeout(ok, ms))
const local = (d) => new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 19)
async function connexion(email, mdp, operation) {
  const r = await appel(null, "POST", "/auth/login", { email, motDePasse: mdp }, undefined, operation)
  if (r.statut !== 200) throw new Error(`connexion ${email} : ${r.statut} ${JSON.stringify(r.donnees)}`)
  return r.donnees.token
}

// ---------------------------------------------------------------- préparation (non mesurée)
console.log(`Préparation : ${N} étudiants, ${SAUVEGARDES} sauvegardes chacun toutes les ${INTERVALLE / 1000} s, arrivées sur ${ETALEMENT / 1000} s, API ${BASE}`)
const admin = await connexion("admin@ept.sn", "admin123")
const prof = await connexion("prof@ept.sn", "prof123")
let r = await appel(admin, "POST", "/admin/promotions", { nom: `Charge ${suffixe}`, annee: "2026-2027" })
if (r.statut !== 201) throw new Error("promotion : " + r.statut)
const promotionId = r.donnees.id
const comptes = []
for (let i = 0; i < N; i++) {
  const email = `charge-${suffixe}-${i}@ept.sn`
  r = await appel(admin, "POST", "/admin/utilisateurs", { nom: "Charge", prenom: `Étudiant ${i}`, email, role: "ETUDIANT", promotionId, numEtudiant: `CH-${suffixe}-${i}` })
  if (r.statut !== 201) throw new Error("étudiant : " + r.statut)
  const provisoire = r.donnees.motDePasseProvisoire
  const t = await connexion(email, provisoire)
  await appel(t, "PUT", "/profil/mot-de-passe", { motDePasseActuel: provisoire, nouveauMotDePasse: "MotDePasseCharge2026" })
  comptes.push(email)
}
// 10 questions : 8 QCM et 2 ouvertes, comme un contrôle ordinaire
const questions = []
for (let i = 1; i <= 8; i++) questions.push({ type: "QCM", enonce: `Question ${i} : quelle réponse est juste ?`, points: 2, estChoixMultiple: false,
  choix: [{ texte: "Réponse A", estCorrect: true }, { texte: "Réponse B", estCorrect: false }, { texte: "Réponse C", estCorrect: false }, { texte: "Réponse D", estCorrect: false }] })
questions.push({ type: "OUVERTE", enonce: "Expliquez le rôle d'un index dans une base de données.", points: 2 })
questions.push({ type: "OUVERTE", enonce: "Comparez TCP et UDP.", points: 2 })
const ouverture = new Date(Date.now() + 15000)
r = await appel(prof, "POST", "/enseignant/evaluations", { titre: `Charge ${suffixe}`, description: "Test de charge", dureeStandard: 60,
  dateOuverture: local(ouverture), dateFermeture: local(new Date(Date.now() + 3 * 3600000)), promotionIds: [promotionId], questions })
if (r.statut !== 201) throw new Error("évaluation : " + r.statut + " " + JSON.stringify(r.donnees))
const evalId = r.donnees.id
r = await appel(prof, "POST", `/enseignant/evaluations/${evalId}/publier`)
if (r.statut !== 200) throw new Error("publication : " + r.statut)
await pause(Math.max(0, ouverture.getTime() - Date.now()) + 1000)

// ---------------------------------------------------------------- charge mesurée : tous les étudiants en même temps
console.log("Charge : connexion, démarrage, sauvegardes, remise, en parallèle")
const debutCharge = performance.now()
await Promise.all(comptes.map(async (email) => {
  await pause(Math.random() * ETALEMENT) // arrivées étalées, comme au début d'un examen
  const jeton = await connexion(email, "MotDePasseCharge2026", "connexion")
  const d = await appel(jeton, "POST", `/soumissions/evaluations/${evalId}/demarrer`, undefined, undefined, "démarrer l'épreuve")
  if (d.statut !== 200 && d.statut !== 201) return
  const copie = d.donnees, session = copie.sessionPassation
  const sujet = (await appel(jeton, "GET", `/soumissions/${copie.id}`, undefined, session, "charger le sujet")).donnees
  const qs = sujet?.evaluation?.questions ?? sujet?.questions ?? []
  let version = copie.versionReponses ?? 0
  for (let k = 1; k <= SAUVEGARDES; k++) {
    await pause(INTERVALLE * (0.5 + Math.random()))
    const reponses = qs.slice(0, Math.ceil((k / SAUVEGARDES) * qs.length)).map((q) => q.choix?.length
      ? { questionId: q.id, choixIds: [q.choix[(k + q.id) % q.choix.length].id] }
      : { questionId: q.id, texteSoumis: "Réponse de l'étudiant, version " + k + ". " + "Un index accélère la recherche. ".repeat(k) })
    const s = await appel(jeton, "PUT", `/soumissions/${copie.id}/sauvegarder`, { reponses, versionAttendue: version }, session, "sauvegarde automatique")
    if (s.statut === 200 && s.donnees?.versionReponses !== undefined) version = s.donnees.versionReponses
    else if (s.statut === 200) version += 1
  }
  await appel(jeton, "POST", `/soumissions/${copie.id}/soumettre`, undefined, session, "remettre la copie")
}))
const dureeCharge = (performance.now() - debutCharge) / 1000

// ---------------------------------------------------------------- résultats
const q = (t, p) => t[Math.min(t.length - 1, Math.ceil(p * t.length) - 1)]
let total = 0, totalErreurs = 0
console.log(`\n${"Opération".padEnd(26)} ${"requêtes".padStart(8)} ${"erreurs".padStart(8)} ${"médiane".padStart(9)} ${"p95".padStart(8)} ${"max".padStart(8)}`)
for (const [op, d] of Object.entries(mesures)) {
  const t = [...d].sort((a, b) => a - b)
  total += t.length; totalErreurs += erreurs[op] ?? 0
  console.log(`${op.padEnd(26)} ${String(t.length).padStart(8)} ${String(erreurs[op] ?? 0).padStart(8)} ${(q(t, 0.5).toFixed(0) + " ms").padStart(9)} ${(q(t, 0.95).toFixed(0) + " ms").padStart(8)} ${(t[t.length - 1].toFixed(0) + " ms").padStart(8)}`)
}
const toutes = Object.values(mesures).flat().sort((a, b) => a - b)
console.log(`${"ensemble".padEnd(26)} ${String(total).padStart(8)} ${String(totalErreurs).padStart(8)} ${(q(toutes, 0.5).toFixed(0) + " ms").padStart(9)} ${(q(toutes, 0.95).toFixed(0) + " ms").padStart(8)} ${(toutes[toutes.length - 1].toFixed(0) + " ms").padStart(8)}`)
console.log(`\n${N} étudiants, ${total} requêtes en ${dureeCharge.toFixed(1)} s (${(total / dureeCharge).toFixed(1)} requêtes/s), ${totalErreurs} erreur(s)`)
console.log(`Requêtes sous 500 ms : ${((toutes.filter((x) => x < 500).length / toutes.length) * 100).toFixed(1)} %`)
process.exit(totalErreurs ? 1 : 0)
