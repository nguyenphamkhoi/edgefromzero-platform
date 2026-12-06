#!/bin/sh
# Entrypoint of the platform image (OPS-07).
#   (none) | app                                start the application
#   generate-signing-key <kid> [--if-missing]   write <JWT_SIGNING_KEYS_DIR>/<kid>.pem (mode 600)
#   copy-web <dir>                              replace the content of <dir> with the SPA build (/app/web)
#   deploy-files                                write a tar of /app/deploy on stdout
set -eu

keys_dir="${JWT_SIGNING_KEYS_DIR:-/keys}"

case "${1:-app}" in
  app)
    exec java -jar /app/app.jar
    ;;
  generate-signing-key)
    [ $# -ge 2 ] || { echo "Usage: generate-signing-key <kid> [--if-missing]" >&2; exit 2; }
    kid="$2"
    if [ "${3:-}" = "--if-missing" ] && [ -e "$keys_dir/$kid.pem" ]; then
      echo "Signing key $kid exists; nothing to do"
      exit 0
    fi
    exec java -cp /app/app.jar -Dloader.main=com.edgefromzero.identity.signingkey.infrastructure.GenerateSigningKey \
      org.springframework.boot.loader.launch.PropertiesLauncher "$kid"
    ;;
  copy-web)
    [ $# -eq 2 ] || { echo "Usage: copy-web <dir>" >&2; exit 2; }
    dir="$2"
    mkdir -p "$dir"
    # New files first (existing ones are overwritten in place), then the files that are no longer in the build.
    cp -R /app/web/. "$dir"/
    (cd "$dir" && find . -type f) | while IFS= read -r f; do
      [ -e "/app/web/$f" ] || rm -f "$dir/$f"
    done
    find "$dir" -mindepth 1 -type d -empty -delete
    echo "Web build copied to $dir"
    ;;
  deploy-files)
    exec tar -C /app/deploy -cf - .
    ;;
  *)
    echo "Unknown command: $1" >&2
    exit 2
    ;;
esac
