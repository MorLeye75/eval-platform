# Sauvegardes de la base (PostgreSQL)

Les copies, les notes et leurs historiques (révisions, paramètres) n'existent que dans PostgreSQL. Ce dossier
fournit une sauvegarde quotidienne gardée hors du serveur et un **essai de restauration** hebdomadaire : une
sauvegarde qu'on n'a jamais restaurée n'est pas une sauvegarde.

| Fichier | Rôle |
|---|---|
| `sauvegarder.sh` | `pg_dump` au format personnalisé, vérifié par `pg_restore --list`, empreinte SHA-256, rotation (14 jours), copie `rsync` hors du serveur |
| `tester-restauration.sh` | Restaure la dernière sauvegarde dans une base temporaire, vérifie l'empreinte et quelques comptes (migration Flyway, utilisateurs, évaluations, copies), puis supprime la base temporaire |
| `eval-sauvegarde.service` / `.timer` | Sauvegarde chaque nuit à 02:30 (rattrapée au démarrage si le serveur était éteint) |
| `eval-restauration.service` / `.timer` | Essai de restauration chaque dimanche à 04:00 |
| `sauvegarde.env.example` | Réglages, à copier dans `/etc/eval-platform/sauvegarde.env` |

## Installation (serveur de la plateforme)

```bash
# 1. Un utilisateur système et un rôle PostgreSQL dédiés à la sauvegarde
sudo useradd --system --create-home eval-sauvegarde
sudo -u postgres psql -c "create role eval_sauvegarde login password '<mot de passe>' createdb;"
sudo -u postgres psql -d eval_platform_db -c "grant pg_read_all_data to eval_sauvegarde;"   # PostgreSQL 14+

# 2. Le mot de passe dans ~/.pgpass (jamais dans les scripts)
echo "127.0.0.1:5432:*:eval_sauvegarde:<mot de passe>" | sudo -u eval-sauvegarde tee ~eval-sauvegarde/.pgpass
sudo chmod 600 ~eval-sauvegarde/.pgpass

# 3. Réglages, dossier et minuteurs
sudo mkdir -p /etc/eval-platform /var/backups/eval-platform
sudo cp sauvegarde.env.example /etc/eval-platform/sauvegarde.env && sudo chmod 600 /etc/eval-platform/sauvegarde.env
sudo chown eval-sauvegarde /var/backups/eval-platform
sudo cp eval-*.service eval-*.timer /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now eval-sauvegarde.timer eval-restauration.timer

# 4. Premier essai, à la main
sudo systemctl start eval-sauvegarde.service && sudo systemctl start eval-restauration.service
journalctl -u eval-sauvegarde -u eval-restauration -n 20
```

`createdb` sert seulement à l'essai de restauration (base temporaire `eval_platform_db_essai_restauration`).

## Copie hors du serveur

Une sauvegarde gardée sur le même disque ne protège ni d'une panne ni d'un vol. Renseigner `SAUVEGARDE_DISTANT`
(destination `rsync` en SSH, par exemple un NAS de l'école) et autoriser la clé SSH de `eval-sauvegarde` sur la
destination. La destination garde sa propre rotation.

**La copie hors du serveur est toujours chiffrée** (AES-256, clé dérivée par PBKDF2) avec la phrase secrète du fichier
`SAUVEGARDE_CLE` (chmod 600) : copies et notes ne quittent jamais le serveur en clair. Sans ce fichier, ou s'il est
lisible par d'autres, la sauvegarde refuse de démarrer. Garder aussi la phrase secrète hors du serveur (coffre de
l'école) : sans elle, la copie distante est illisible. Pour restaurer depuis la copie distante :

```bash
sha256sum --check eval_platform_db-AAAAMMJJ-HHMMSS.dump.enc.sha256
openssl enc -d -aes-256-cbc -pbkdf2 -iter 200000 -pass file:/etc/eval-platform/sauvegarde.cle -in eval_platform_db-AAAAMMJJ-HHMMSS.dump.enc -out eval_platform_db-AAAAMMJJ-HHMMSS.dump
sha256sum eval_platform_db-AAAAMMJJ-HHMMSS.dump > eval_platform_db-AAAAMMJJ-HHMMSS.dump.sha256
./tester-restauration.sh eval_platform_db-AAAAMMJJ-HHMMSS.dump   # empreinte obligatoire : refusée sans elle
```

Essayé dans un PostgreSQL 16 jetable : refus sans clé ou avec une clé lisible par tous, aucun fichier en clair à
destination, copie déchiffrée identique à la sauvegarde locale, restauration refusée sans empreinte.

## Avant une mise à jour

```bash
sudo systemctl start eval-sauvegarde.service   # sauvegarde à jour
# … mise à jour : nouveau .jar, Flyway applique les migrations au démarrage
```

Retour arrière après une migration : arrêter le backend, restaurer la sauvegarde dans la base (`pg_restore --clean
--if-exists --no-owner -d eval_platform_db <fichier.dump>`), redéployer l'ancienne version.

## Surveillance

`systemctl list-timers 'eval-*'` montre la prochaine exécution ; un échec apparaît dans `systemctl --failed` et dans
`journalctl`. L'essai de restauration échoue (code de sortie 1) si la sauvegarde manque, si son empreinte ne
correspond plus ou si la base restaurée est incomplète.
