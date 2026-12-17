# Ward's image: the screens (frontend) and the API (backend) in a single jar, in a single container.
#
#   1. "frontend": Node builds the screens (frontend/dist: index.html, .js, .css)
#   2. "backend":  Maven copies that build into src/main/resources/static and builds the Spring Boot jar
#   3. final:      only Java (JRE) and the jar, which already has the screens inside
#
# Spring serves what is in static/ by itself (/ → index.html, /assets/... → .js and .css), and SpaController
# returns index.html for the React routes (/sign-in). That way, screens and API share the same origin.
#
# The project files do not change: the copy into static/ only happens in here, during the build.
# Build, from the project root:  docker build -t ward .
#
# Each base image is pinned to its digest (@sha256:…), not only to its tag: a tag can be moved to other contents, a
# digest cannot. To update one, read the tag's current digest and swap it here (the tag stays beside it, to read).

# --- Stage 1: screens ---
FROM node:22-alpine@sha256:1314fb30ec37592d5845e5a160d522c0e680972aa534549940b8d73bde88481a AS frontend
WORKDIR /build

# First only package.json and the lock: Docker caches this layer, so the dependencies are only downloaded
# again when they change (and not on every code change)
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund

COPY frontend/ ./
# checks the types (tsc) and builds dist/
RUN npm run build

# --- Stage 2: backend ---
FROM maven:3.9-eclipse-temurin-21@sha256:99e61abcff91a9b1333463bd8451fb18495d6eba9250ac66a338b518f8278320 AS backend
WORKDIR /build

COPY backend/pom.xml .
RUN mvn -q dependency:go-offline

COPY backend/src ./src
COPY --from=frontend /build/dist ./src/main/resources/static
# Tests do not run here: they start their own database with Docker and run in CI
RUN mvn -q package -DskipTests

# --- Stage 3: run ---
# Alpine variant (minimal Linux): a much smaller image, which matters in Google Cloud's image registry
FROM eclipse-temurin:21-jre-alpine@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70
WORKDIR /app

# The system packages' security fixes, even before the base image is rebuilt: the digest above pins a snapshot, and
# Alpine publishes fixes (busybox, OpenSSL…) sooner than eclipse-temurin rebuilds its image. Trivy checks the result.
RUN apk upgrade --no-cache

# Does not run as root: if someone breaks into the application, they have no power over the container
RUN addgroup -S ward && adduser -S -G ward ward
USER ward

COPY --from=backend /build/target/*.jar app.jar

EXPOSE 8080
# MaxRAMPercentage: the JVM uses up to 75% of the container's memory (the rest is for Java itself and the system).
# Without it, in a 512 MB container Java may go over the limit and be killed.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
