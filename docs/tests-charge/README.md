# Test de charge de la passation

`test-charge.mjs` simule une promotion entière qui compose en même temps, par l'API, comme le ferait le navigateur :
connexion, démarrage de l'épreuve, chargement du sujet, sauvegardes automatiques, remise. Il mesure le temps de réponse
de chaque requête (médiane, 95e centile, maximum) et compte les erreurs.

La préparation n'est pas mesurée : une promotion, ses étudiants (mot de passe provisoire changé) et un contrôle de
10 questions (8 QCM, 2 ouvertes) sont créés par les comptes de démonstration `admin@ept.sn` et `prof@ept.sn`.

```bash
# backend sur PostgreSQL, profil dev (comptes de démonstration), journal SQL coupé
docker run -d --name eval-charge-pg -e POSTGRES_PASSWORD=charge -e POSTGRES_DB=eval_platform_db -p 55432:5432 postgres:16
SPRING_PROFILES_ACTIVE=dev SERVER_PORT=18095 DB_URL=jdbc:postgresql://localhost:55432/eval_platform_db DB_PASSWORD=charge \
  SPRING_JPA_SHOW_SQL=false CORRECTION_IA_FOURNISSEUR=simule java -jar eval-platform-backend/target/backend-0.0.1-SNAPSHOT.jar

# usage : URL, étudiants, sauvegardes par étudiant, intervalle entre deux envois (ms), étalement des arrivées (ms)
node docs/tests-charge/test-charge.mjs http://localhost:18095/api 120 6 30000 60000   # conditions réelles
node docs/tests-charge/test-charge.mjs http://localhost:18095/api 60 10 1000 2000     # épreuve compressée (stress)
```

## Résultats du 5 décembre 2026

Machine de développement (Intel Core i7-8650U, 4 cœurs, 16 Go), qui fait tourner à la fois le générateur de charge, le
serveur et PostgreSQL (conteneur Docker) : les chiffres sont prudents, un serveur dédié ferait mieux.

**Conditions réelles** : 120 étudiants qui arrivent en une minute, envoi au serveur toutes les 30 s environ (comme
l'application), 6 envois chacun.

| Opération | Requêtes | Erreurs | Médiane | 95e centile | Maximum |
| :-- | --: | --: | --: | --: | --: |
| connexion | 120 | 0 | 155 ms | 200 ms | 256 ms |
| démarrer l'épreuve | 120 | 0 | 65 ms | 120 ms | 522 ms |
| charger le sujet | 120 | 0 | 44 ms | 68 ms | 93 ms |
| sauvegarde automatique | 720 | 0 | 64 ms | 100 ms | 234 ms |
| remettre la copie | 120 | 0 | 44 ms | 61 ms | 82 ms |
| **ensemble** | **1 200** | **0** | **63 ms** | **160 ms** | **522 ms** |

99,9 % des requêtes sous 500 ms (une seule au-dessus : un démarrage à 522 ms).

**Épreuve compressée (stress)** : toute l'épreuve tient en une vingtaine de secondes, un envoi toutes les secondes
environ, soit une charge environ trente fois plus forte que la réalité.

| Étudiants | Requêtes | Erreurs | Débit | Médiane | 95e centile | Sous 500 ms |
| --: | --: | --: | --: | --: | --: | --: |
| 60 | 840 | 0 | 42 req/s | 370 ms | 1 286 ms | 64 % |
| 120 | 1 680 | 0 | 66 req/s | 705 ms | 2 239 ms | 34 % |

Aucune erreur dans aucun cas. Sous stress, le temps de réponse monte mais rien ne casse ; la connexion est la plus
lente, car le hachage BCrypt du mot de passe est volontairement coûteux.
