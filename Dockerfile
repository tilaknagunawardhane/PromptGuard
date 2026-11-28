# syntax=docker/dockerfile:1
# =====================================================================
# Multi-stage build:
#   Stage 1 "build": big image WITH Maven + JDK → compiles the code into a .jar
#   Stage 2 "run":   small image with ONLY the JRE → runs the .jar
# The final image doesn't contain Maven or source code, so it is smaller and safer.
# =====================================================================

# ---------- Stage 1: build ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

# Copy pom.xml FIRST and download dependencies. Docker caches this layer,
# so libraries are only re-downloaded when pom.xml changes, not on every code change.
COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -q dependency:go-offline

# Now copy the source code and build the jar (tests run separately: see README).
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -q package -DskipTests

# ---------- Stage 2: run ----------
FROM eclipse-temurin:21-jre
WORKDIR /app

# Don't run as root inside the container (security best practice).
RUN useradd --system --uid 1001 spring
USER spring

COPY --from=build /app/target/promptguard-*.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
