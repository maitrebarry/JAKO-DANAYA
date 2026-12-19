# ===============================
# Backend Dockerfile (Spring Boot)
# Java 21 – Multi-stage
# ===============================

# -------- BUILD STAGE --------
FROM maven:3.9.6-eclipse-temurin-21 AS build
WORKDIR /build

# Copier tous les fichiers
COPY . .

# Build du JAR - CORRECTION ICI !!!
RUN mvn -f backend/pom.xml -B -DskipTests package

# -------- RUNTIME STAGE --------
FROM eclipse-temurin:21-jre
WORKDIR /app

# Copier le jar généré
COPY --from=build /build/backend/target/backend-0.0.1-SNAPSHOT.jar app.jar

EXPOSE 8085
# Sans réglage, Java n'utilise que le quart de la mémoire du serveur (128 Mo sur 512) : elle s'épuisait
# avec quelques utilisateurs. Dosage mesuré pour 512 Mo ; au-delà de 45 %, le serveur est tué par Render.
# Si la mémoire s'épuise quand même, le serveur s'arrête et Render le relance, au lieu de rester bloqué.
ENV MALLOC_ARENA_MAX=2
ENTRYPOINT ["java","-XX:MaxRAMPercentage=45","-XX:TieredStopAtLevel=1","-XX:+UseSerialGC","-Xss512k","-XX:+ExitOnOutOfMemoryError","-jar","/app/app.jar"]
