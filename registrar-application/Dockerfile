FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
COPY registration-application/gradlew ./gradlew
COPY registration-application/gradle ./gradle
COPY registrar-application ./registrar-application
RUN ./gradlew -p registrar-application --no-daemon bootJar

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /workspace/registrar-application/build/libs/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]