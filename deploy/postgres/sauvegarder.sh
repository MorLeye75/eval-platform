#!/usr/bin/env bash
# Sauvegarde de la base de la plateforme (copies, notes, historiques) : pg_dump au format personnalisé, empreinte
# SHA-256, rotation, copie facultative hors du serveur. Lancé chaque nuit par eval-sauvegarde.timer, et à la main
# avant chaque mise à jour.
#
# Connexion : variables libpq habituelles (PGHOST, PGPORT, PGUSER, PGDATABASE) et mot de passe dans ~/.pgpass, jamais
# en clair dans ce script. Réglages facultatifs :
#   SAUVEGARDE_DOSSIER   dossier local des sauvegardes        (défaut : /var/backups/eval-platform)
#   SAUVEGARDE_JOURS     nombre de jours gardés localement    (défaut : 14)
#   SAUVEGARDE_DISTANT   destination rsync hors du serveur, ex. sauvegarde@nas.ept.sn:/eval-platform (défaut : aucune)
#   SAUVEGARDE_CLE       fichier de la phrase secrète (chmod 600) qui chiffre la copie hors du serveur ; obligatoire
#                        avec SAUVEGARDE_DISTANT : les copies et les notes ne quittent jamais le serveur en clair
set -euo pipefail

DOSSIER="${SAUVEGARDE_DOSSIER:-/var/backups/eval-platform}"
JOURS="${SAUVEGARDE_JOURS:-14}"
BASE="${PGDATABASE:-eval_platform_db}"

# Revue : une copie hors du serveur part toujours chiffrée ; réglage incomplet = refus avant toute sauvegarde
if [[ -n "${SAUVEGARDE_DISTANT:-}" ]]; then
  CLE="${SAUVEGARDE_CLE:-}"
  if [[ -z "$CLE" || ! -r "$CLE" ]]; then
    echo "ÉCHEC : SAUVEGARDE_DISTANT est défini mais SAUVEGARDE_CLE (fichier de la phrase secrète) est absent ou illisible." >&2
    exit 1
  fi
  if [[ "$(stat -c %a "$CLE")" != "600" && "$(stat -c %a "$CLE")" != "400" ]]; then
    echo "ÉCHEC : $CLE doit être lisible par son propriétaire seulement (chmod 600)." >&2
    exit 1
  fi
fi

mkdir -p "$DOSSIER"
chmod 700 "$DOSSIER"
umask 077

horodatage="$(date +%Y%m%d-%H%M%S)"
fichier="$DOSSIER/${BASE}-${horodatage}.dump"
temporaire="$fichier.partiel"

# Écrit d'abord dans un fichier partiel : une sauvegarde interrompue ne passe jamais pour une sauvegarde complète
pg_dump --format=custom --compress=6 --no-owner --dbname="$BASE" --file="$temporaire"
pg_restore --list "$temporaire" > /dev/null   # le fichier est lisible par pg_restore
mv "$temporaire" "$fichier"
( cd "$DOSSIER" && sha256sum "$(basename "$fichier")" > "$(basename "$fichier").sha256" )

taille="$(du -h "$fichier" | cut -f1)"
echo "Sauvegarde écrite : $fichier ($taille)"

# Rotation locale : les sauvegardes plus anciennes que JOURS jours sont supprimées (jamais la plus récente)
find "$DOSSIER" -maxdepth 1 -name "${BASE}-*.dump" -mtime +"$JOURS" ! -path "$fichier" -print -delete
find "$DOSSIER" -maxdepth 1 -name "${BASE}-*.dump.sha256" -mtime +"$JOURS" -delete

# Copie hors du serveur : une sauvegarde sur la même machine ne protège pas d'une panne de disque. Revue : chiffrée
# (AES-256, clé dérivée de la phrase secrète par PBKDF2), avec l'empreinte du fichier chiffré ; le clair reste ici.
if [[ -n "${SAUVEGARDE_DISTANT:-}" ]]; then
  chiffre="$fichier.enc"
  openssl enc -aes-256-cbc -pbkdf2 -iter 200000 -salt -in "$fichier" -out "$chiffre" -pass file:"$CLE"
  ( cd "$DOSSIER" && sha256sum "$(basename "$chiffre")" > "$(basename "$chiffre").sha256" )
  rsync -a "$chiffre" "$chiffre.sha256" "$SAUVEGARDE_DISTANT/"
  rm -f "$chiffre" "$chiffre.sha256"
  echo "Copie chiffrée hors du serveur : $SAUVEGARDE_DISTANT"
fi
