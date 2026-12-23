
# ==========================
# Stage 1: Build Auth Service
# ==========================

FROM eclipse-temurin:21-jdk AS builder

WORKDIR /app

COPY .mvn/ .mvn/
COPY mvnw pom.xml ./

COPY legacy-monolith/pom.xml legacy-monolith/pom.xml
COPY auth-service/pom.xml auth-service/pom.xml

RUN chmod +x mvnw

RUN ./mvnw -B -pl auth-service -am dependency:go-offline

COPY auth-service/src/ auth-service/src/

RUN ./mvnw -B -pl auth-service -am \
    clean package -DskipTests


# ==========================
# Stage 2: Runtime
# ==========================

FROM eclipse-temurin:21-jre

WORKDIR /app

RUN groupadd --system --gid 10001 airline \
    && useradd --system \
       --uid 10001 \
       --gid airline \
       airline

COPY --from=builder --chown=10001:10001 \
    /app/auth-service/target/auth-service-0.0.1-SNAPSHOT.jar \
    /app/app.jar

USER 10001:10001

EXPOSE 8081

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
