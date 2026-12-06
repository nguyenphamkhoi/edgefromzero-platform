# Backup image (OPS-11, ADR 0018): PostgreSQL 16 client and server tools, curl and openssl, nothing else.
# Built on the VPS from ./backup, the files deploy.sh copies out of the app image (plan decision 37).
# The user "backup" has uid 10001, the uid of the app: it can read the uploads and the signing keys (mode 600) that the
# app writes, and initdb (restore-test.sh) refuses to run as root.
FROM postgres:16.4-alpine
RUN apk add --no-cache curl openssl \
    && adduser -D -u 10001 backup \
    && mkdir -p /backup /status /restore \
    && chown backup:backup /status /restore
COPY lib.sh backup.sh restore-test.sh fetch.sh /backup/
RUN chmod 755 /backup/*.sh
ENV PATH=/backup:$PATH
WORKDIR /backup
USER backup
ENTRYPOINT []
CMD ["backup.sh", "--dry-run"]
