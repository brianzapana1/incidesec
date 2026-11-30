# IncideSec — imagen UNICA de demostracion cloud (frontend React + API Spring Boot, mismo origen). Construccion en tres etapas; no usa rutas locales ni docs/.
#   docker build -t incidesec-cloud .
#   docker run --rm -p 8080:8080 -e SPRING_PROFILES_ACTIVE=cloud -e INCIDESEC_DB_URL=... -e INCIDESEC_DB_USER=... -e INCIDESEC_DB_PASSWORD=... \
#              -e INCIDESEC_CORS_ORIGINS=https://<su-url> incidesec-cloud
# Ver DESPLIEGUE_CLOUD.md (variables, Neon, Render y comprobaciones).

FROM node:24-slim AS frontend
WORKDIR /w/frontend
RUN npm install -g pnpm@11.3.0
COPY frontend/package.json frontend/pnpm-lock.yaml ./
RUN pnpm install --frozen-lockfile
COPY frontend/ ./
RUN pnpm build

FROM maven:3.9-eclipse-temurin-21 AS backend
WORKDIR /w/backend
COPY backend/pom.xml ./
RUN mvn -B -ntp -q dependency:go-offline
COPY backend/src ./src
COPY --from=frontend /w/frontend/dist ./src/main/resources/static
RUN mvn -B -ntp -q -DskipTests package && cp target/backend-0.0.1-SNAPSHOT.jar /w/incidesec.jar

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 --create-home incidesec && mkdir -p /datos/evidencias /datos/logos && chown -R incidesec /datos
COPY --from=backend /w/incidesec.jar /app/incidesec.jar
USER incidesec
ENV SPRING_PROFILES_ACTIVE=cloud \
    INCIDESEC_EVIDENCIAS_DIR=/datos/evidencias \
    INCIDESEC_LOGO_DIR=/datos/logos \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+UseSerialGC -Xss512k -XX:MaxMetaspaceSize=160m -XX:TieredStopAtLevel=1 -Djava.security.egd=file:/dev/urandom"
EXPOSE 8080
# Los archivos de /datos son EFIMEROS en un hosting gratuito (se pierden al reiniciar): ver DESPLIEGUE_CLOUD.md.
ENTRYPOINT ["java", "-jar", "/app/incidesec.jar"]
