# Contexto: la raíz del repositorio.  docker build -f deploy/Dockerfile -t folio:1.0.0 .
# Versiones fijas para que la imagen sea reproducible: súbalas a menudo, porque ahí llegan los parches del sistema.
FROM node:24.24.0-alpine AS web
WORKDIR /web
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

FROM eclipse-temurin:21.0.13.1_2-jdk-noble AS app
WORKDIR /src
COPY backend/.mvn .mvn
COPY backend/mvnw backend/pom.xml ./
RUN chmod +x mvnw && ./mvnw -q -B dependency:go-offline
COPY backend/src src
COPY --from=web /web/dist src/main/resources/static
RUN ./mvnw -q -B -DskipTests package && cp target/folio-*.jar /folio.jar

FROM eclipse-temurin:21.0.13.1_2-jre-noble
# La imagen base tarda en recoger los parches de Ubuntu: se aplican aquí. Para renovarlos, construya con --no-cache.
RUN apt-get update && apt-get upgrade -y && apt-get install -y --no-install-recommends tesseract-ocr tesseract-ocr-spa curl && rm -rf /var/lib/apt/lists/* \
 && useradd --system --uid 10001 --create-home folio && mkdir -p /data && chown folio /data
COPY --from=app /folio.jar /app/folio.jar
USER folio
WORKDIR /data
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=4s --start-period=60s CMD curl -fs http://127.0.0.1:8081/actuator/health/readiness || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-jar", "/app/folio.jar"]
