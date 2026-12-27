# Stratégie de déploiement

Comment la plateforme serait mise en production à l'EPT. Ce document fixe les choix et les grandes étapes ; il ne
décrit pas un déploiement réalisé.

## Architecture cible

```
Navigateur ──HTTPS──▶ nginx (ex. eval.ept.sn)
                        ├── /        → frontend statique (build Vite)
                        └── /api/    → backend Spring Boot (.jar, service système, 127.0.0.1:8080)
                                          ├── PostgreSQL (même serveur, accès local uniquement)
                                          ├── Judge0 (hôte interne dédié, jamais exposé)
                                          ├── SMTP de l'établissement (mot de passe oublié)
                                          └── Modèle d'IA de l'école (V2, deploy/ia : vLLM ou Ollama, hôte interne)
                                              ou Groq (facultatif : le texte des réponses sort de l'école)
```

Un seul serveur Linux suffit pour une école (2 vCPU, 4 Go de RAM), plus un hôte pour Judge0 et, pour l'IA hébergée,
un serveur avec GPU (voir `deploy/ia`). Seul nginx est joignable de l'extérieur.

## Choix

| Choix | Raison |
|---|---|
| **Sans Docker pour l'application** | Un .jar, des fichiers statiques et PostgreSQL : peu de pièces, faciles à vérifier et à maintenir par l'équipe de l'école. Seul Judge0, qui l'impose, tourne avec son docker-compose (`deploy/judge0`). |
| **Serveur Linux de l'établissement** (Ubuntu) | Les copies et les notes restent dans l'école (souveraineté) ; pas d'abonnement. |
| **nginx en frontal, HTTPS** (Let's Encrypt) | Un seul domaine pour le frontend et l'API : pas de CORS ouvert, cache des fichiers statiques, certificat renouvelé automatiquement. |
| **Backend en service système** (systemd) | Redémarrage automatique, journal centralisé, démarrage avec le serveur. |
| **PostgreSQL local, migrations Flyway** | Le schéma se met à jour seul au démarrage (V1 à V26 aujourd'hui) ; Hibernate vérifie qu'il correspond au code. |
| **Judge0 sur un hôte séparé** | Le code des étudiants ne s'exécute jamais sur le serveur de la plateforme ; Judge0 exige les cgroups v1 (Ubuntu 20.04, ou plus récent réglé). |
| **Correction IA simulée par défaut** | Le vrai modèle (Groq) envoie le texte des réponses à un tiers : à activer seulement avec l'accord de l'établissement. |
| **V2 : modèle d'IA hébergé à l'école** (`deploy/ia`) | Un modèle à poids ouverts de la même famille (gpt-oss-20b par défaut, gpt-oss-120b avec une carte de 80 Go) sur un serveur interne, même format d'API : seules les variables `LLM_*` changent, plus rien ne sort de l'école. http et clé facultative acceptés seulement sur le réseau interne. |
| **V2 : Judge0 en production** (`deploy/judge0`) | Hôte dédié, écoute sur l'interface interne, secrets générés, pare-feu posé dans `DOCKER-USER` (Docker contourne ufw), vérification quotidienne. |

## Grandes étapes

1. **Construire** depuis la branche principale, CI verte : le `.jar` du backend et le build statique du frontend.
2. **Préparer le serveur** : Java 21, PostgreSQL, nginx ; une base et un utilisateur dédiés.
3. **Configurer** par variables d'environnement, dans un seul fichier protégé : secrets de la base et des jetons,
   adresse publique, SMTP, Judge0, IA, et `SERVER_ADDRESS=127.0.0.1` pour que le backend n'écoute que la machine.
   Sans secret, sans SMTP, ou avec un secret trop court, le backend refuse de démarrer. Les profils `dev` et
   `h2-dev` refusent une adresse publique.
4. **Démarrer** le backend (les migrations s'appliquent), servir le frontend par nginx, activer HTTPS.
5. **Installer Judge0** sur l'hôte interne (`deploy/judge0/README.md`, section « Mise en production ») et vérifier une
   exécution (`verifier.sh`) ; si l'école héberge l'IA, démarrer le modèle (`deploy/ia`) et le vérifier
   (`ModeleReelIntegrationTest`).
6. **Créer le premier administrateur** : en production, aucun compte de démonstration n'existe. Au démarrage,
   s'il n'y a aucun administrateur actif, `ADMIN_EMAIL` et `ADMIN_MOT_DE_PASSE` créent ce compte avec un mot de
   passe provisoire, à changer à la première connexion. Les variables peuvent ensuite être retirées.
   L'administrateur crée ensuite les promotions, importe les étudiants (CSV) et crée les enseignants.
7. **Vérifier** : page de connexion en HTTPS, e-mail de réinitialisation reçu, une épreuve d'essai de bout en bout.

Toutes les variables sont décrites dans `eval-platform-backend/README.md`.

## Sécurité

- Secrets uniquement dans l'environnement du serveur, jamais dans le dépôt ; le fichier `.env` local est ignoré par git.
- Seuls les ports 80 et 443 sont ouverts ; PostgreSQL et Judge0 n'acceptent que le serveur de la plateforme.
- `FORWARD_HEADERS_STRATEGY=native` derrière nginx, pour que la limite des tentatives de connexion voie la vraie
  adresse des clients.
- Swagger et les comptes de démonstration sont désactivés hors développement.
- Le navigateur garde le jeton dans un cookie HttpOnly `eval_jeton` (`SameSite=Lax`, `Secure` en HTTPS). Les
  mutations authentifiées par ce cookie exigent `X-Requested-With: eval-platform`. La connexion et la
  réinitialisation restent publiques même si ce cookie est déjà présent. Les clients d'API continuent
  d'envoyer `Authorization: Bearer`.
- nginx (`deploy/nginx/eval-platform.conf`) ajoute `X-Frame-Options`, `Referrer-Policy`, `X-Content-Type-Options`
  et une CSP ; le backend pose les mêmes en-têtes si nginx ne les a pas encore.
- Un mot de passe choisi a 10 caractères au moins, une lettre et un chiffre. Les demandes de lien de
  réinitialisation sont plafonnées par compte et par adresse IP. Le lien porte le jeton dans le fragment
  (`/reset-password#…`), pour qu'il n'apparaisse pas dans les journaux du serveur web.

## Exploitation

- **Sauvegardes** (`deploy/postgres`) : `pg_dump` chaque nuit (02:30), vérifié et signé d'une empreinte SHA-256,
  14 jours gardés sur le serveur et une copie hors du serveur (`rsync`) ; **essai de restauration** automatique chaque
  dimanche dans une base temporaire. Une sauvegarde à la main avant chaque mise à jour.
- **E-mails** (mot de passe oublié) : SMTP de l'établissement par `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT` (587),
  `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD`, `SPRING_MAIL_PROPERTIES_MAIL_SMTP_STARTTLS_ENABLE=true`,
  `MAIL_EXPEDITEUR`, `SMTP_NOM_EHLO` (nom public du serveur) et `FRONTEND_URL` (adresse publique, utilisée dans le
  lien `FRONTEND_URL/reset-password#<jeton>`). L'envoi réel est vérifié par un test
  contre un vrai serveur SMTP (`EnvoiEmailSmtpReelIntegrationTest`) ; en production, demander un lien pour un compte de
  test et vérifier sa réception. Hors développement, sans `SPRING_MAIL_HOST`, le backend refuse de démarrer.
- **Paramètres métier** (marge de tolérance, seuil de réussite, blocage des connexions, seuil de collage) : modifiables
  par un administrateur dans l'application, avec motif et historique ; pas de redéploiement.
- **Mises à jour** hors période d'examen : sauvegarde, nouveau `.jar` et nouveau frontend, redémarrage (Flyway applique
  les nouvelles migrations). Retour arrière : version précédente et, si une migration est passée, la sauvegarde.
- **Surveillance** : journal du service (`journalctl`), espace disque, renouvellement du certificat ; essai complet
  avant chaque examen important.

## Risques et réponses

| Risque | Réponse |
|---|---|
| Panne du serveur pendant un examen | Les copies sont sauvegardées en continu (navigateur et serveur) et reprennent au redémarrage ; la clôture automatique traite ensuite les copies abandonnées. |
| Judge0 indisponible | La remise n'en dépend pas : nouvelles tentatives, puis correction manuelle ; l'enseignant note le code depuis la copie. |
| Fournisseur IA indisponible ou refusé | Correcteur simulé ou notes à la main : aucune note n'est jamais écrite sans l'enseignant. |
| Plusieurs instances du backend | Non prévu : les compteurs de tentatives de connexion sont en mémoire et les paramètres modifiés par l'administrateur sont relus toutes les 30 s ; une seule instance suffit pour une école. |
| Perte de données | Sauvegarde quotidienne hors serveur, et avant chaque mise à jour ; restauration essayée chaque semaine. |

## Hors périmètre

Conteneurisation complète de l'application, haute disponibilité (plusieurs serveurs), hébergement permanent de Judge0 :
à décider avec l'établissement selon ses moyens.
