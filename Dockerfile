
# ==========================
# Stage 1: Build application
# ==========================

FROM eclipse-temurin:21-jdk AS builder

WORKDIR /app

COPY .mvn/ .mvn/
COPY mvnw pom.xml ./

COPY legacy-monolith/pom.xml legacy-monolith/pom.xml

RUN chmod +x mvnw

RUN ./mvnw -B -pl legacy-monolith -am dependency:go-offline

COPY legacy-monolith/src/ legacy-monolith/src/

RUN ./mvnw -B -pl legacy-monolith -am clean package -DskipTests


# ==========================
# Stage 2: Runtime image
# ==========================

FROM eclipse-temurin:21-jre

WORKDIR /app

RUN groupadd --system airline \
    && useradd --system --gid airline airline

COPY --from=builder --chown=airline:airline \
    /app/legacy-monolith/target/flightservice-0.0.1-SNAPSHOT.jar \
    /app/app.jar

USER airline

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
