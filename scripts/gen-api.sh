#!/bin/sh
# Writes the OpenAPI document from the backend (web layer only, no database, no Docker) and turns it into
# frontend/src/shared/types/api.ts. Run from anywhere: sh scripts/gen-api.sh
set -eu

root=$(cd "$(dirname "$0")/.." && pwd)
document="$root/backend/target/openapi.json"

echo "gen-api: writing the OpenAPI document (OpenApiDocumentIT)"
mkdir -p "$root/backend/target"
rm -f "$document"
(cd "$root/backend" && ./mvnw -q verify -Dit.test=OpenApiDocumentIT -Dtest=NoSuchUnitTest \
    -Dsurefire.failIfNoSpecifiedTests=false -Dfailsafe.failIfNoSpecifiedTests=false \
    -Dspotless.check.skip=true -Dopenapi.write=true -Dopenapi.output="$document") >"$root/backend/target/gen-api.log" 2>&1 || {
    tail -n 40 "$root/backend/target/gen-api.log"
    echo "gen-api: the OpenAPI document could not be written" >&2
    exit 1
}
[ -s "$document" ] || { echo "gen-api: $document was not written" >&2; exit 1; }
echo "gen-api: wrote backend/target/openapi.json"

if [ ! -f "$root/frontend/package.json" ]; then
    echo "gen-api: TypeScript step skipped, frontend/package.json is missing (OPS-03 frontend slice not built yet)"
    exit 0
fi

mkdir -p "$root/frontend/openapi"
cp "$document" "$root/frontend/openapi/platform.json"

if command -v corepack >/dev/null 2>&1; then
    pnpm_cmd="corepack pnpm"
elif command -v pnpm >/dev/null 2>&1; then
    pnpm_cmd="pnpm"
else
    pnpm_cmd="npx --yes pnpm@9"
fi
echo "gen-api: generating src/shared/types/api.ts with: $pnpm_cmd gen:api"
# shellcheck disable=SC2086
(cd "$root/frontend" && $pnpm_cmd gen:api)
echo "gen-api: done"
