#!/bin/sh
# Allow ports 443 and 80 for Cloudflare's address ranges only (OPS-08, ADR 0016, DEPLOYMENT.md §4 and §5).
#   cloudflare-ips.sh [--dry-run]        run as root; --dry-run prints the rules and changes nothing
# CF_IPS_DIR=<dir with ips-v4 and ips-v6> reads the lists from files instead of the network (tests).
# Docker's published ports bypass ufw, so the same ranges are mirrored in the DOCKER-USER chain (chain CF-WEB).
# An empty list or a line that is not a CIDR aborts before any change: the old rules stay.
set -eu

dry=0
[ "${1:-}" = "--dry-run" ] && dry=1
if [ "$dry" -eq 0 ] && [ "$(id -u)" -ne 0 ]; then
  echo "cloudflare-ips.sh: run as root" >&2
  exit 1
fi

scratch="$(mktemp -d)"
trap 'rm -rf "$scratch"' EXIT

fetch() {
  if [ -n "${CF_IPS_DIR:-}" ]; then
    cp "$CF_IPS_DIR/ips-$1" "$scratch/$1"
  else
    curl -fsS --max-time 30 "https://www.cloudflare.com/ips-$1" -o "$scratch/$1"
  fi
}

check() {
  [ -s "$scratch/$1" ] || { echo "cloudflare-ips.sh: empty $1 list; rules unchanged" >&2; exit 1; }
  while IFS= read -r line; do
    [ -n "$line" ] || continue
    ok=0
    if [ "$1" = v4 ]; then
      printf '%s\n' "$line" | grep -Eq '^[0-9]{1,3}(\.[0-9]{1,3}){3}/[0-9]{1,2}$' && ok=1
    else
      printf '%s\n' "$line" | grep -Eq '^[0-9a-fA-F:]+/[0-9]{1,3}$' && ok=1
    fi
    if [ "$ok" -eq 0 ]; then
      echo "cloudflare-ips.sh: '$line' is not a CIDR; rules unchanged" >&2
      exit 1
    fi
  done <"$scratch/$1"
}

for v in v4 v6; do
  fetch "$v" || { echo "cloudflare-ips.sh: cannot read the $v list; rules unchanged" >&2; exit 1; }
  check "$v"
done

run() {
  if [ "$dry" -eq 1 ]; then echo "+ $*"; else "$@"; fi
}

# ufw: drop the old rules commented cloudflare (highest number first), add the new ones.
if [ "$dry" -eq 0 ]; then
  ufw status numbered | sed -n 's/^\[ *\([0-9]*\)\].*# cloudflare$/\1/p' | sort -rn | while read -r n; do
    ufw --force delete "$n" >/dev/null
  done
else
  echo "+ delete every ufw rule commented cloudflare"
fi
for v in v4 v6; do
  while IFS= read -r cidr; do
    [ -n "$cidr" ] || continue
    for port in 443 80; do
      run ufw allow proto tcp from "$cidr" to any port "$port" comment cloudflare
    done
  done <"$scratch/$v"
done

# DOCKER-USER: published ports are DNATed before this chain, so match container ports 80 and 443 arriving from outside.
iface="${CF_IFACE:-$(ip route show default 2>/dev/null | awk '{print $5; exit}')}"
iface="${iface:-eth0}"
mirror() { # <iptables command> <list name>
  cmd="$1"
  list="$scratch/$2"
  if [ "$dry" -eq 0 ] && ! $cmd -n -L DOCKER-USER >/dev/null 2>&1; then
    echo "cloudflare-ips.sh: no DOCKER-USER chain for $cmd (Docker not running); skipped" >&2
    return 0
  fi
  run $cmd -N CF-WEB 2>/dev/null || true
  run $cmd -F CF-WEB
  while IFS= read -r cidr; do
    [ -n "$cidr" ] || continue
    run $cmd -A CF-WEB -s "$cidr" -j RETURN
  done <"$list"
  run $cmd -A CF-WEB -j DROP
  if [ "$dry" -eq 1 ] || ! $cmd -C DOCKER-USER -i "$iface" -p tcp -m multiport --dports 80,443 -j CF-WEB 2>/dev/null; then
    run $cmd -I DOCKER-USER -i "$iface" -p tcp -m multiport --dports 80,443 -j CF-WEB
  fi
}
mirror iptables v4
mirror ip6tables v6
echo "cloudflare-ips.sh: $(wc -l <"$scratch/v4" | tr -d ' ') IPv4 and $(wc -l <"$scratch/v6" | tr -d ' ') IPv6 ranges"
