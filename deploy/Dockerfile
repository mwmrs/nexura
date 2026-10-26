# syntax=docker/dockerfile:1
# Nexura app image. Build context: repository root.
#   docker build -f deploy/Dockerfile -t nexura .
# The builder runs on the build platform (the JAR is platform independent),
# the runtime image is built for each target platform (linux/amd64, linux/arm64).

FROM --platform=$BUILDPLATFORM maven:3.9-eclipse-temurin-26@sha256:b2c1ad85954592f9928e84327c65201f308ad9b5d8ed7d5b823717c97bf23fbb AS build
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -ntp package -pl app -am -DskipTests -Dquarkus.quinoa.run-tests=false

FROM eclipse-temurin:21-jre-alpine@sha256:b48e02e0ea88d7bfb305335df94923bdef394905f4147dccd52e873cf17b1088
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
