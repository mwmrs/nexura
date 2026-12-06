# syntax=docker/dockerfile:1
# Nexura app image. Build context: repository root.
#   docker build -f deploy/Dockerfile -t nexura .
# The builder runs on the build platform (the JAR is platform independent),
# the runtime image is built for each target platform (linux/amd64, linux/arm64).

# Runtime base with the libvips CLI that re-encodes uploaded images (SPEC §11). Dev mode and the
# tests run vips in a container built from this stage, so they use exactly this version. It comes
# first: the classic builder (Testcontainers) builds every stage before the target.
FROM eclipse-temurin:25-jre-alpine@sha256:69c2a26e9894016e274c880fa542956d005b3755f84db765145185e87405bd89 AS runtime-base
RUN apk upgrade --no-cache \
    && apk add --no-cache vips-tools

FROM --platform=$BUILDPLATFORM maven:3.10.0-eclipse-temurin-27@sha256:a83dca2f65c72ace081f55a63231adbd6d88741caa4fdc68f7d5c9e450d1070c AS build
WORKDIR /src
# Git commit of the build for the admin overview; the context has no .git (.dockerignore, git archive).
#   docker build --build-arg NEXURA_COMMIT=$(git rev-parse --short HEAD) -f deploy/Dockerfile .
ARG NEXURA_COMMIT=unknown
ENV NEXURA_COMMIT=$NEXURA_COMMIT
COPY . .
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -ntp package -pl app -am -DskipTests -Dquarkus.quinoa.run-tests=false

FROM runtime-base
RUN addgroup -S -g 10001 nexura \
    && adduser -S -D -H -u 10001 -G nexura nexura \
    && mkdir -p /data/themes
WORKDIR /app
COPY --from=build --chown=root:root /src/app/target/quarkus-app/ /app/
USER 10001:10001
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=40 -Djava.io.tmpdir=/tmp -Dvertx.cacheDirBase=/tmp/vertx" \
    QUARKUS_PROFILE=prod
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/quarkus-run.jar"]
