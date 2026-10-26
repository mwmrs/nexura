# syntax=docker/dockerfile:1
# Nexura app image. Build context: repository root.
#   docker build -f deploy/Dockerfile -t nexura .
# The builder runs on the build platform (the JAR is platform independent),
# the runtime image is built for each target platform (linux/amd64, linux/arm64).

FROM --platform=$BUILDPLATFORM maven:3.9-eclipse-temurin-21@sha256:99e61abcff91a9b1333463bd8451fb18495d6eba9250ac66a338b518f8278320 AS build
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -ntp package -pl app -am -DskipTests -Dquarkus.quinoa.run-tests=false

FROM eclipse-temurin:25-jre-alpine@sha256:b7528962e65d43064d8a8b67ba175367896bc948363ea2d3fcd7f10d34e1f048
RUN apk upgrade --no-cache \
    && addgroup -S -g 10001 nexura \
    && adduser -S -D -H -u 10001 -G nexura nexura
WORKDIR /app
COPY --from=build --chown=root:root /src/app/target/quarkus-app/ /app/
USER 10001:10001
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -Djava.io.tmpdir=/tmp -Dvertx.cacheDirBase=/tmp/vertx" \
    QUARKUS_PROFILE=prod
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/quarkus-run.jar"]
