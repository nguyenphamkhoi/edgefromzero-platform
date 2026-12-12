#!/bin/sh
# The launch stack (MIG-05): the production compose file with the e2e override and its test-only values.
#   stack.sh up        self-signed pair (once), signing key and SPA into the volumes, then up --wait
#   stack.sh down      stop and delete the stack with its volumes
#   stack.sh compose <args...>   any other docker compose command on the stack (logs, ps, stop app, ...)
# Run from the repository root. The image must exist: docker build -f backend/Dockerfile -t "$IMAGE" .
# Variables: E2E_PROJECT (efz-e2e), IMAGE_TAG (e2e), E2E_HTTPS_PORT (443), E2E_MAILPIT_PORT (8025), APP_PUBLIC_URL
# (https://localhost; set it with the port when E2E_HTTPS_PORT is not 443).
set -eu

cd "$(dirname "$0")/../.."
project="${E2E_PROJECT:-efz-e2e}"
export IMAGE_TAG="${IMAGE_TAG:-e2e}"
image="ghcr.io/nguyenphamkhoi/edgefromzero-platform:$IMAGE_TAG"
kid=e2e-1

compose() {
  docker compose -p "$project" -f deploy/prod/compose.prod.yml -f deploy/e2e/compose.e2e.yml \
    --env-file deploy/e2e/e2e.env "$@"
}

case "${1:-}" in
  up)
    if [ ! -f deploy/e2e/certs/origin.pem ]; then
      mkdir -p deploy/e2e/certs
      openssl req -x509 -newkey rsa:2048 -nodes -days 7 -subj "/CN=localhost" \
        -addext "subjectAltName=DNS:localhost" \
        -keyout deploy/e2e/certs/origin.key -out deploy/e2e/certs/origin.pem 2>/dev/null
      # Caddy runs as root in its container; the key is a throwaway test key.
      chmod 644 deploy/e2e/certs/origin.key
    fi
    docker image inspect "$image" >/dev/null 2>&1 || {
      echo "stack.sh: image $image is missing (docker build -f backend/Dockerfile -t $image .)" >&2
      exit 1
    }
    # Plain docker run, as on the VPS (LOCAL_DEVELOPMENT.md, "Production stack locally"); the volumes get the project's
    # names, so compose finds them.
    docker volume create --label com.docker.compose.project="$project" --label com.docker.compose.volume=keys \
      "${project}_keys" >/dev/null
    docker volume create --label com.docker.compose.project="$project" --label com.docker.compose.volume=web \
      "${project}_web" >/dev/null
    docker run --rm -v "${project}_keys:/keys" "$image" generate-signing-key "$kid" --if-missing
    docker run --rm -v "${project}_web:/srv/web" "$image" copy-web /srv/web
    compose up -d --wait
    ;;
  down)
    compose down -v --remove-orphans
    ;;
  compose)
    shift
    compose "$@"
    ;;
  *)
    echo "Usage: stack.sh up|down|compose <docker compose arguments>" >&2
    exit 2
    ;;
esac
