FROM golang:1.24-alpine AS build
ARG MINIO_VERSION=RELEASE.2025-10-15T17-29-55Z
ARG MC_VERSION=RELEASE.2025-08-13T08-35-41Z
RUN apk add --no-cache git
ENV CGO_ENABLED=0
RUN go install github.com/minio/minio@${MINIO_VERSION}
RUN go install github.com/minio/mc@${MC_VERSION}

FROM alpine:3.22
RUN apk add --no-cache ca-certificates curl \
    && addgroup -S minio && adduser -S minio -G minio \
    && mkdir /data && chown minio:minio /data
COPY --from=build /go/bin/minio /go/bin/mc /usr/local/bin/
USER minio
ENV MC_CONFIG_DIR=/tmp/mc
EXPOSE 9000 9001
ENTRYPOINT ["minio"]
CMD ["server", "/data", "--console-address", ":9001"]
