# Imagen de producción de Sección Crítica. Construye el jar y lo ejecuta con un JRE, sin Maven ni código fuente.
# Uso local:  docker build -t seccion-critica . && docker run -p 8080:8080 --env-file .env seccion-critica

FROM eclipse-temurin:21-jdk@sha256:a23dfdaf46f0fed2a5332565fe504fc02cfe0149ca68f6a58722ab96020cf68d AS construccion
WORKDIR /app
# Primero solo lo necesario para bajar dependencias: se reutiliza en la caché mientras el pom no cambie.
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -q -B dependency:go-offline -DskipTests
COPY src/ src/
# Las pruebas corren en CI (necesitan Docker para PostgreSQL); aquí solo se empaqueta.
RUN ./mvnw -q -B -o package -DskipTests -Djacoco.skip=true && cp target/seccion-critica-*.jar app.jar

FROM eclipse-temurin:21-jre@sha256:29a28010cbba870b62ada5c495c258393aef8476c9ba886059de4901024bbd6b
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
