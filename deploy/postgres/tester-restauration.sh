#!/usr/bin/env bash
# Restauration testée : la sauvegarde la plus récente (ou celle donnée en argument) est restaurée dans une base
# temporaire, quelques contrôles sont faits, puis la base temporaire est supprimée. La base de production n'est jamais
# touchée. À lancer chaque semaine (eval-restauration.timer) et après tout changement de version de PostgreSQL.
#
# Usage : tester-restauration.sh [fichier.dump]
# Connexion : variables libpq (PGHOST, PGPORT, PGUSER) et ~/.pgpass ; l'utilisateur doit pouvoir créer une base.
set -euo pipefail

DOSSIER="${SAUVEGARDE_DOSSIER:-/var/backups/eval-platform}"
BASE="${PGDATABASE:-eval_platform_db}"
ESSAI="${BASE}_essai_restauration"

fichier="${1:-$(ls -1t "$DOSSIER"/"${BASE}"-*.dump 2>/dev/null | head -n 1 || true)}"
if [[ -z "$fichier" || ! -f "$fichier" ]]; then
  echo "ÉCHEC : aucune sauvegarde trouvée dans $DOSSIER" >&2
  exit 1
fi

# Empreinte obligatoire (revue) : sans elle, rien ne prouve que le fichier n'a pas été abîmé depuis la sauvegarde
if [[ ! -f "$fichier.sha256" ]]; then
  echo "ÉCHEC : empreinte $fichier.sha256 absente, la sauvegarde n'est pas vérifiable" >&2
  exit 1
fi
( cd "$(dirname "$fichier")" && sha256sum --check --quiet "$(basename "$fichier").sha256" )

nettoyer() { dropdb --if-exists "$ESSAI" > /dev/null 2>&1 || true; }
trap nettoyer EXIT
nettoyer
createdb "$ESSAI"
pg_restore --no-owner --exit-on-error --dbname="$ESSAI" "$fichier"

requete() { psql --dbname="$ESSAI" --tuples-only --no-align --command="$1"; }

migration="$(requete "select max(version::int) from flyway_schema_history where success")"
utilisateurs="$(requete "select count(*) from utilisateurs")"
evaluations="$(requete "select count(*) from evaluations")"
copies="$(requete "select count(*) from soumissions")"

if [[ -z "$migration" || "$utilisateurs" -lt 1 ]]; then
  echo "ÉCHEC : la base restaurée est incomplète (migration=$migration, utilisateurs=$utilisateurs)" >&2
  exit 1
fi
echo "Restauration réussie : $(basename "$fichier")"
echo "  migration V$migration, $utilisateurs utilisateurs, $evaluations évaluations, $copies copies"
