# Build stage: Maven-wrapper + JDK 21 (parent POM dicteert release 21).
# Hele repo nodig: aggregator-POM verwijst naar alle modules.
FROM eclipse-temurin:21-jdk AS build
WORKDIR /build
COPY . .
RUN --mount=type=cache,target=/root/.m2 ./mvnw -q -B -pl shopping-list-service -am package -DskipTests

# Runtime stage
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /build/shopping-list-service/target/*.jar app.jar
EXPOSE 8085
ENTRYPOINT ["java", "-jar", "/app/app.jar"]