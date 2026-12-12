# One image for the whole platform: the SPA build and the jar (OPS-07). Build from the repository root:
#   docker build -f backend/Dockerfile -t ghcr.io/nguyenphamkhoi/edgefromzero-platform:local .
# No secret is passed as a build argument or copied into the image.

# --- web: the React SPA ---
FROM node:22.12.0-bookworm-slim AS web
WORKDIR /build/frontend
# The corepack bundled with this Node knows outdated npm signing keys ("Cannot find matching keyid"); 0.31.0 has the
# current ones.
RUN npm install -g corepack@0.31.0 && corepack enable
COPY frontend/package.json frontend/pnpm-lock.yaml ./
RUN corepack pnpm install --frozen-lockfile
COPY frontend/ ./
# The bundle check inside the build has read dist/.vite/manifest.json; the build tool's folder is not served.
RUN corepack pnpm build && rm -rf dist/.vite

# --- jar: the Spring Boot application (CI has run the tests) ---
FROM eclipse-temurin:21.0.5_11-jdk-noble AS jar
WORKDIR /build/backend
COPY backend/mvnw backend/pom.xml ./
COPY backend/.mvn .mvn
# The wrapper's download of Maven fails now and then on CI runners; try again before failing the build.
RUN chmod +x mvnw && for attempt in 1 2 3 4 5; do \
      ./mvnw -B -q dependency:go-offline && break; \
      [ "$attempt" = 5 ] && exit 1; sleep $((attempt * 15)); \
    done
COPY backend/src src
RUN ./mvnw -B -DskipTests package

# --- runtime: JRE 21 with the OCR engine for the chart reader ---
FROM eclipse-temurin:21.0.5_11-jre-noble AS runtime
RUN apt-get update \
    && apt-get install -y --no-install-recommends tesseract-ocr tesseract-ocr-eng curl \
    && rm -rf /var/lib/apt/lists/* \
    && useradd --uid 10001 --user-group --no-create-home --shell /usr/sbin/nologin app \
    && mkdir -p /app/web /app/deploy /data/uploads /keys /srv/web \
    && chown -R 10001:10001 /data/uploads /keys /srv/web
COPY --from=jar /build/backend/target/platform.jar /app/app.jar
COPY --from=web /build/frontend/dist /app/web
COPY deploy/prod/ /app/deploy/
COPY deploy/backup/ /app/deploy/backup/
COPY backend/docker/entrypoint.sh /app/entrypoint.sh
RUN chmod 755 /app/entrypoint.sh
USER app
WORKDIR /app
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
    CMD curl -fsS http://localhost:8080/livez || exit 1
ENTRYPOINT ["/app/entrypoint.sh"]
CMD ["app"]
