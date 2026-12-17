# Imagen de producción de Sección Crítica. Construye el jar y lo ejecuta con un JRE, sin Maven ni código fuente.
# Uso local:  docker build -t seccion-critica . && docker run -p 8080:8080 --env-file .env seccion-critica

FROM eclipse-temurin:21-jdk AS construccion
WORKDIR /app
# Primero solo lo necesario para bajar dependencias: se reutiliza en la caché mientras el pom no cambie.
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -q -B dependency:go-offline -DskipTests
COPY src/ src/
# Las pruebas corren en CI (necesitan Docker para PostgreSQL); aquí solo se empaqueta.
RUN ./mvnw -q -B -o package -DskipTests -Djacoco.skip=true && cp target/seccion-critica-*.jar app.jar

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 seccion
WORKDIR /app
COPY --from=construccion /app/app.jar app.jar
USER seccion
ENV SPRING_PROFILES_ACTIVE=prod \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xss512k"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
