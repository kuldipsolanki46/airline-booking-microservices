
# ==================== BUILD STAGE ====================

FROM eclipse-temurin:21-jdk AS builder

WORKDIR /app

# Copy Maven wrapper and dependency configuration.
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./

RUN chmod +x mvnw

# Download Maven dependencies.
RUN ./mvnw -B dependency:go-offline

# Copy application source code.
COPY src/ src/

# Build the executable Spring Boot JAR.
RUN ./mvnw -B clean package -DskipTests


# ==================== RUNTIME STAGE ====================

FROM eclipse-temurin:21-jre

WORKDIR /app

# Create a non-root application user.
RUN groupadd --system airline \
    && useradd --system --gid airline airline

# Copy only the executable JAR from the build stage.
COPY --from=builder --chown=airline:airline \
    /app/target/flightservice-0.0.1-SNAPSHOT.jar \
    /app/app.jar

USER airline

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
