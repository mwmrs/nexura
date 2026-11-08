# syntax=docker/dockerfile:1
# Nexura app image. Build context: repository root.
#   docker build -f deploy/Dockerfile -t nexura .
# The builder runs on the build platform (the JAR is platform independent),
# the runtime image is built for each target platform (linux/amd64, linux/arm64).

# Runtime base with the libvips CLI that re-encodes uploaded images (SPEC §11). Dev mode and the
# tests run vips in a container built from this stage, so they use exactly this version. It comes
# first: the classic builder (Testcontainers) builds every stage before the target.
FROM eclipse-temurin:25-jre-alpine@sha256:56f273059de6b13a6b49fe0ded691ed2d0399bbee76156a8f2d385f7524a3d43 AS runtime-base
RUN apk upgrade --no-cache \
    && apk add --no-cache vips-tools

FROM --platform=$BUILDPLATFORM maven:3.9-eclipse-temurin-26@sha256:b2c1ad85954592f9928e84327c65201f308ad9b5d8ed7d5b823717c97bf23fbb AS build
WORKDIR /src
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
