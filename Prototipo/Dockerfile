# Imagen de producción de Sección Crítica. Construye el jar y lo ejecuta con un JRE, sin Maven ni código fuente.
# Uso local:  docker build -t seccion-critica . && docker run -p 8080:8080 --env-file .env seccion-critica

FROM eclipse-temurin:25-jdk@sha256:a3004be8af9de358fb952d3535a3c3475d16d32430b9dff29f91a6fb8f9c8677 AS construccion
WORKDIR /app
# Primero solo lo necesario para bajar dependencias: se reutiliza en la caché mientras el pom no cambie.
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -q -B dependency:go-offline -DskipTests
COPY src/ src/
# Las pruebas corren en CI (necesitan Docker para PostgreSQL); aquí solo se empaqueta.
RUN ./mvnw -q -B -o package -DskipTests -Djacoco.skip=true && cp target/seccion-critica-*.jar app.jar

FROM eclipse-temurin:25-jre@sha256:daac5882d913911e9e6a8636545b89fa774963a97a2f18f57825d288246ff15a
RUN useradd --system --uid 10001 seccion
WORKDIR /app
COPY --from=construccion /app/app.jar app.jar
USER seccion
# Sin -XX:TieredStopAtLevel=1: con solo el compilador C1, /oferta rendía ~35 peticiones/s; con C2 y SpEL
# compilado, ~82 (ver Prototipo/rendimiento). Cuesta ~70 MB más de memoria (~290 MB de 512 MB bajo carga).
ENV SPRING_PROFILES_ACTIVE=prod \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC -Xss512k"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
