# syntax=docker/dockerfile:1
# Nexura app image. Build context: repository root.
#   docker build -f deploy/Dockerfile -t nexura .
# The builder runs on the build platform (the JAR is platform independent),
# the runtime image is built for each target platform (linux/amd64, linux/arm64).

# Runtime base with the libvips CLI that re-encodes uploaded images (SPEC §11). Dev mode and the
# tests run vips in a container built from this stage, so they use exactly this version. It comes
# first: the classic builder (Testcontainers) builds every stage before the target.
FROM eclipse-temurin:21-jre-alpine@sha256:b48e02e0ea88d7bfb305335df94923bdef394905f4147dccd52e873cf17b1088 AS runtime-base
RUN apk upgrade --no-cache \
    && apk add --no-cache vips-tools

FROM --platform=$BUILDPLATFORM maven:3.9-eclipse-temurin-21@sha256:99e61abcff91a9b1333463bd8451fb18495d6eba9250ac66a338b518f8278320 AS build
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
