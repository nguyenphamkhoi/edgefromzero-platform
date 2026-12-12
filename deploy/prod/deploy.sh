#!/bin/sh
# Deploy one image tag (OPS-08, DEPLOYMENT.md §7 and §8).
#   deploy.sh [--dry-run] <tag>      tag: main or sha-<7 to 40 hex digits>
# Under the CI key's forced command the tag arrives in SSH_ORIGINAL_COMMAND instead of $1.
# Steps: pull, refresh the server files from the image, copy the SPA into the web volume, write IMAGE_TAG into .env,
# up, wait for /readyz. On failure the same steps run with the tag in current-tag. Exit: 0 deployed, 1 failed (rolled
# back when possible), 2 bad tag or usage, 3 another deploy is running.
set -eu

IMAGE="${IMAGE:-ghcr.io/nguyenphamkhoi/edgefromzero-platform}"
PLATFORM_DIR="${PLATFORM_DIR:-/opt/platform}"
READY_TIMEOUT="${READY_TIMEOUT:-180}"
COMPOSE="docker compose -f compose.prod.yml"

dry=0
if [ "${1:-}" = "--dry-run" ]; then
  dry=1
  shift
fi
tag="${1:-${SSH_ORIGINAL_COMMAND:-}}"

valid_tag() {
  case "$1" in
    main) return 0 ;;
    sha-*)
      hex="${1#sha-}"
      case "$hex" in
        *[!0-9a-f]* | '') return 1 ;;
      esac
      [ "${#hex}" -ge 7 ] && [ "${#hex}" -le 40 ]
      ;;
    *) return 1 ;;
  esac
}

if ! valid_tag "$tag"; then
  echo "deploy.sh: tag must be main or sha-<7 to 40 hex digits>" >&2
  exit 2
fi

# Run a command, or print it in --dry-run.
run() {
  if [ "$dry" -eq 1 ]; then
    echo "+ $*"
  else
    "$@"
  fi
}

say() { echo "deploy.sh: $*"; }

if [ "$dry" -eq 0 ]; then
  cd "$PLATFORM_DIR"
  [ -f .env ] || { echo "deploy.sh: $PLATFORM_DIR/.env is missing (DEPLOYMENT.md §7)" >&2; exit 1; }
  # One run at a time.
  if command -v flock >/dev/null 2>&1; then
    exec 9>"$PLATFORM_DIR/.deploy.lock"
    flock -n 9 || { echo "deploy.sh: another deploy is running" >&2; exit 3; }
  else
    mkdir "$PLATFORM_DIR/.deploy.lock.d" 2>/dev/null || { echo "deploy.sh: another deploy is running" >&2; exit 3; }
    trap 'rmdir "$PLATFORM_DIR/.deploy.lock.d"' EXIT
  fi
else
  say "dry run in $PLATFORM_DIR; nothing is executed"
fi

# Copy the server files that ship in the image (/app/deploy). A changed deploy.sh is written next to it as
# deploy.sh.new and never replaces the running script.
refresh_files() {
  if [ "$dry" -eq 1 ]; then
    echo "+ docker run --rm $IMAGE:$1 deploy-files | tar -x -C <scratch dir>"
    echo "+ copy compose.prod.yml Caddyfile old-site-redirects.caddy cloudflare-ips.sh systemd/ backup/ to $PLATFORM_DIR; deploy.sh -> deploy.sh.new when it differs"
    return 0
  fi
  scratch="$(mktemp -d)"
  if ! docker run --rm "$IMAGE:$1" deploy-files | tar -x -C "$scratch"; then
    rm -rf "$scratch"
    return 1
  fi
  for f in compose.prod.yml Caddyfile old-site-redirects.caddy cloudflare-ips.sh; do
    if [ -f "$scratch/$f" ]; then cp "$scratch/$f" "$PLATFORM_DIR/$f"; fi
  done
  for d in systemd backup; do
    if [ -d "$scratch/$d" ]; then
      mkdir -p "$PLATFORM_DIR/$d"
      cp -R "$scratch/$d/." "$PLATFORM_DIR/$d/"
    fi
  done
  # The backup and app services bind-mount these files; without them docker would create directories, and the backup
  # user (uid 10001) must be able to write them.
  for f in backup-status restore-status; do
    [ -f "$PLATFORM_DIR/$f" ] || touch "$PLATFORM_DIR/$f"
    chmod 666 "$PLATFORM_DIR/$f"
  done
  if [ -f "$scratch/deploy.sh" ] && ! cmp -s "$scratch/deploy.sh" "$PLATFORM_DIR/deploy.sh"; then
    cp "$scratch/deploy.sh" "$PLATFORM_DIR/deploy.sh.new"
    say "deploy.sh changed in this image: review it and run 'mv deploy.sh.new deploy.sh'"
  fi
  rm -rf "$scratch"
}

# Write IMAGE_TAG into .env, keeping the file's mode.
set_image_tag() {
  if [ "$dry" -eq 1 ]; then
    echo "+ set IMAGE_TAG=$1 in $PLATFORM_DIR/.env"
    return 0
  fi
  tmp="$(mktemp)"
  { grep -v '^IMAGE_TAG=' .env || true; echo "IMAGE_TAG=$1"; } >"$tmp"
  cat "$tmp" >.env
  rm -f "$tmp"
}

wait_ready() {
  if [ "$dry" -eq 1 ]; then
    echo "+ poll '$COMPOSE exec -T app curl -fsS localhost:8080/readyz' every 3 s for up to $READY_TIMEOUT s"
    return 0
  fi
  waited=0
  while [ "$waited" -lt "$READY_TIMEOUT" ]; do
    if $COMPOSE exec -T app curl -fsS localhost:8080/readyz >/dev/null 2>&1; then
      return 0
    fi
    sleep 3
    waited=$((waited + 3))
  done
  say "/readyz did not answer within $READY_TIMEOUT s"
  return 1
}

# Every step returns 1 on failure: the caller tests the function in an if, where set -e is off.
deploy_tag() {
  say "deploying $IMAGE:$1"
  run docker pull "$IMAGE:$1" || return 1
  refresh_files "$1" || return 1
  run docker run --rm -v platform_web:/srv/web "$IMAGE:$1" copy-web /srv/web || return 1
  set_image_tag "$1" || return 1
  run $COMPOSE up -d --remove-orphans || return 1
  wait_ready || return 1
}

current=""
if [ -f "$PLATFORM_DIR/current-tag" ]; then current="$(cat "$PLATFORM_DIR/current-tag")"; fi

if deploy_tag "$tag"; then
  if [ "$dry" -eq 1 ]; then
    echo "+ previous-tag := ${current:-<none>}; current-tag := $tag"
  else
    if [ -n "$current" ] && [ "$current" != "$tag" ]; then echo "$current" >"$PLATFORM_DIR/previous-tag"; fi
    echo "$tag" >"$PLATFORM_DIR/current-tag"
  fi
  say "deployed $tag"
  exit 0
fi

say "deploy of $tag failed"
if [ -n "$current" ] && [ "$current" != "$tag" ]; then
  if deploy_tag "$current"; then
    echo "deploy.sh: rolled back to $current" >&2
  else
    echo "deploy.sh: rollback to $current failed too; the stack needs a hand (docker compose logs)" >&2
  fi
else
  echo "deploy.sh: nothing to roll back to (no earlier current-tag)" >&2
fi
exit 1
