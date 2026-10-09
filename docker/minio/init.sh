#!/bin/sh
set -eu

mc alias set local http://minio:9000 "$MINIO_ROOT_USER" "$MINIO_ROOT_PASSWORD" --path on >/dev/null
mc mb --ignore-existing local/vietlineage-media
mc mb --ignore-existing local/vietlineage-evidence
mc anonymous set download local/vietlineage-media
mc anonymous set none local/vietlineage-evidence
mc version enable local/vietlineage-evidence

# Check a real object before the backend enables private-bucket-confirmed.
printf 'Local development fixture only.\n' > /tmp/private-probe.txt
mc cp /tmp/private-probe.txt local/vietlineage-evidence/healthcheck/private-probe.txt >/dev/null
status=$(curl --silent --output /dev/null --write-out '%{http_code}' \
    http://minio:9000/vietlineage-evidence/healthcheck/private-probe.txt)
test "$status" = 403
printf 'MinIO buckets ready; private anonymous GET denied (403).\n'
