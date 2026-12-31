ARG RUNTIME_IMAGE=eclipse-temurin:25-jre-alpine

FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace

COPY gradlew ./
COPY gradle/ gradle/
COPY build.gradle.kts settings.gradle.kts ./
COPY src/main/ src/main/

RUN --mount=type=cache,id=registration-application-gradle,target=/root/.gradle,sharing=locked \
    ./gradlew --no-daemon --build-cache bootJar

FROM ${RUNTIME_IMAGE}
WORKDIR /app
COPY --from=build /workspace/build/libs/*.jar app.jar
COPY --chmod=755 tl-sync /usr/local/bin/tl-sync
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
