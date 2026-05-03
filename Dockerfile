# ─────────────────────────────────────────────────────────────────────────────
# Multi-stage Dockerfile for Spring Boot 3.2+ with Java 21 (Virtual Threads)
# ─────────────────────────────────────────────────────────────────────────────

# Stage 1: Build
FROM eclipse-temurin:21-jdk-jammy AS builder

WORKDIR /build

# Copy Maven project
COPY pom.xml .
COPY src ./src

# Build the application with layered JAR support
RUN --mount=type=cache,target=/root/.m2 \
    apt-get update && apt-get install -y maven && \
    mvn clean package -DskipTests -Pspring-boot-build

# Extract layers for efficient Docker caching
RUN java -Djarmode=layertools -jar target/*.jar extract


# Stage 2: Runtime
FROM eclipse-temurin:21-jre-jammy

WORKDIR /app

# Install curl for healthcheck
RUN apt-get update && apt-get install -y curl && rm -rf /var/lib/apt/lists/*

# Copy layered JAR from builder (most efficient for caching)
COPY --from=builder /build/spring-boot-loader/ ./
COPY --from=builder /build/dependencies/ ./dependencies/
COPY --from=builder /build/snapshot-dependencies/ ./snapshot-dependencies/
COPY --from=builder /build/application/ ./application/

# Create non-root user for security
RUN useradd -m -u 1000 appuser && chown -R appuser:appuser /app
USER appuser

# Environment variables for virtual threads and JVM tuning
ENV JAVA_OPTS="-XX:+UseVirtualThreads -XX:+UseZGC -XX:MaxRAMPercentage=75.0"

# Expose port
EXPOSE 8000

# Health check
HEALTHCHECK --interval=10s --timeout=5s --retries=5 \
    CMD curl -f http://localhost:8000/actuator/health || exit 1

# Run the application (entry point is in Spring Boot loader)
ENTRYPOINT exec java $JAVA_OPTS -cp BOOT-INF/lib/*:BOOT-INF/classes:. \
    -Dspring.config.location=classpath:application.yml \
    com.citycomplaints.CityComplaintsApplication
