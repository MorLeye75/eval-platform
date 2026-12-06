#!/usr/bin/env bash
# Pare-feu de l'hôte Judge0 (production) : seul le serveur de la plateforme atteint Judge0 (port 2358).
#
# Attention : Docker publie ses ports par ses propres règles iptables, avant ufw. Fermer 2358 dans ufw ne suffit donc
# pas : la restriction est posée dans la chaîne DOCKER-USER, que Docker consulte en premier et ne modifie jamais.
#
# Usage (root) : PLATEFORME_IP=10.0.4.10 [ADMIN_RESEAU=10.0.4.0/24] ./pare-feu.sh
#   PLATEFORME_IP  adresse du serveur de la plateforme, seul client autorisé de Judge0
#   ADMIN_RESEAU   réseau autorisé en SSH (défaut : le réseau /24 de PLATEFORME_IP)
# Rendre les règles permanentes : apt install iptables-persistent && netfilter-persistent save
set -euo pipefail

PLATEFORME_IP="${PLATEFORME_IP:?définir PLATEFORME_IP (adresse du serveur de la plateforme)}"
ADMIN_RESEAU="${ADMIN_RESEAU:-${PLATEFORME_IP%.*}.0/24}"
PORT=2358

if [[ "$(id -u)" -ne 0 ]]; then
  echo "À lancer en root (sudo)." >&2
  exit 1
fi
if ! [[ "$PLATEFORME_IP" =~ ^[0-9]{1,3}(\.[0-9]{1,3}){3}$ ]]; then
  echo "PLATEFORME_IP doit être une adresse IPv4 : $PLATEFORME_IP" >&2
  exit 1
fi

# 1. Hôte : tout est fermé en entrée, sauf SSH depuis le réseau d'administration
ufw --force reset > /dev/null
ufw default deny incoming
ufw default allow outgoing
ufw allow from "$ADMIN_RESEAU" to any port 22 proto tcp comment "SSH administration"
ufw --force enable

# 2. Conteneurs : Judge0 seulement depuis la plateforme (règles en tête de DOCKER-USER, rejouées sans doublon)
iptables -N DOCKER-USER 2> /dev/null || true
while iptables -C DOCKER-USER -p tcp --dport "$PORT" -j DROP 2> /dev/null; do
  iptables -D DOCKER-USER -p tcp --dport "$PORT" -j DROP
done
while iptables -C DOCKER-USER -p tcp --dport "$PORT" -s "$PLATEFORME_IP" -j ACCEPT 2> /dev/null; do
  iptables -D DOCKER-USER -p tcp --dport "$PORT" -s "$PLATEFORME_IP" -j ACCEPT
done
iptables -I DOCKER-USER 1 -p tcp --dport "$PORT" -j DROP
iptables -I DOCKER-USER 1 -p tcp --dport "$PORT" -s "$PLATEFORME_IP" -j ACCEPT

# 3. IPv6 : la plateforme parle à Judge0 en IPv4 ; en IPv6, le port est fermé à tous (sans doublon au second passage)
if command -v ip6tables > /dev/null 2>&1; then
  ip6tables -N DOCKER-USER 2> /dev/null || true
  while ip6tables -C DOCKER-USER -p tcp --dport "$PORT" -j DROP 2> /dev/null; do
    ip6tables -D DOCKER-USER -p tcp --dport "$PORT" -j DROP
  done
  ip6tables -I DOCKER-USER 1 -p tcp --dport "$PORT" -j DROP
fi

echo "Pare-feu posé : SSH depuis $ADMIN_RESEAU, Judge0 ($PORT) depuis $PLATEFORME_IP seulement."
echo "Vérifier depuis le serveur de la plateforme : JUDGE0_TOKEN=… ./verifier.sh http://<adresse interne de cet hôte>:$PORT"
echo "Vérifier depuis une autre machine : la connexion au port $PORT doit échouer."
