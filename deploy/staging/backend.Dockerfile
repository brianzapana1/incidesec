# Backend IncideSec (Spring Boot 4.1.2, Java 21). Usa el JAR ejecutable ya construido y verificado: mvn -B -ntp -DskipTests package
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 incidesec && mkdir -p /datos/evidencias /datos/logos && chown -R incidesec /datos
COPY backend/target/backend-0.0.1-SNAPSHOT.jar /app/incidesec.jar
USER incidesec
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-jar", "/app/incidesec.jar"]
