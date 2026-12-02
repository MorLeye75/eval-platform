#!/usr/bin/env bash
# Crée judge0.conf à partir de judge0.conf.example avec des secrets aléatoires (jeton d'accès, mots de passe Redis et
# PostgreSQL), lisible par root seulement. Refuse d'écraser un judge0.conf existant. Affiche le jeton à reporter dans
# JUDGE0_TOKEN côté backend, et rien d'autre.
#
# Usage : ./generer-secrets.sh [dossier]   (défaut : le dossier du script)
set -euo pipefail

DOSSIER="${1:-$(cd "$(dirname "$0")" && pwd)}"
MODELE="$DOSSIER/judge0.conf.example"
CIBLE="$DOSSIER/judge0.conf"

if [[ -e "$CIBLE" ]]; then
  echo "judge0.conf existe déjà : rien n'est modifié (le supprimer d'abord pour en générer un nouveau)." >&2
  exit 1
fi

secret() { openssl rand -hex 24; }
jeton="$(secret)"

umask 077
sed -e "s|^AUTHN_TOKEN=.*|AUTHN_TOKEN=$jeton|" \
    -e "s|^REDIS_PASSWORD=.*|REDIS_PASSWORD=$(secret)|" \
    -e "s|^POSTGRES_PASSWORD=.*|POSTGRES_PASSWORD=$(secret)|" \
    "$MODELE" > "$CIBLE"

if grep -v "^#" "$CIBLE" | grep -q "à-renseigner"; then
  rm -f "$CIBLE"
  echo "ÉCHEC : une valeur à renseigner est restée dans judge0.conf." >&2
  exit 1
fi

chmod 600 "$CIBLE"
echo "judge0.conf créé (droits 600)."
echo "À reporter côté backend : JUDGE0_TOKEN=$jeton"
