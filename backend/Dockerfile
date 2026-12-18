# =============================================================================
# Build Stage
# =============================================================================
FROM maven:3.9.6-eclipse-temurin-21-jammy AS build
WORKDIR /app

# Use Google's Maven Central mirror to avoid HTTP 429 rate-limiting on shared cloud build IPs
RUN mkdir -p /root/.m2 && \
    printf '<settings>\n  <mirrors>\n    <mirror>\n      <id>google-maven-central</id>\n      <name>GCS Maven Central mirror</name>\n      <url>https://maven-central.storage-download.googleapis.com/maven2</url>\n      <mirrorOf>central</mirrorOf>\n    </mirror>\n  </mirrors>\n</settings>\n' > /root/.m2/settings.xml

# Cache Maven dependencies
COPY pom.xml .
RUN mvn dependency:go-offline -B -Dmaven.artifact.threads=3 -Daether.connector.http.retryHandler.count=5

# Copy source code and build production package, then extract fat jar for faster startup
COPY src ./src
RUN mvn clean package -DskipTests -B -Dmaven.artifact.threads=3 -Daether.connector.http.retryHandler.count=5 && \
    cp target/monday-backend-*.jar /app/app.jar && \
    java -Djarmode=tools -jar /app/app.jar extract --destination /app/extracted

# =============================================================================
# Production Runtime Stage
# =============================================================================
FROM eclipse-temurin:21-jre-jammy

# Install curl for container health checks and create unprivileged user
RUN apt-get update && \
    apt-get install -y --no-install-recommends curl && \
    rm -rf /var/lib/apt/lists/* && \
    groupadd -r monday && \
    useradd -r -g monday -d /app -s /sbin/nologin monday

WORKDIR /app

# Copy extracted application (unpacked JAR + lib/) from build stage
COPY --from=build --chown=monday:monday /app/extracted /app/extracted

# Drop root privileges
USER monday:monday

# Runtime configuration
ENV PORT=8080 \
    JAVA_OPTS="-XX:+UseContainerSupport -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:MaxRAMPercentage=60.0 -XX:InitialRAMPercentage=25.0 -Xss512k -XX:MaxMetaspaceSize=160m -Djava.security.egd=file:/dev/./urandom -Dfile.encoding=UTF-8"

EXPOSE 8080

# Health check using Actuator readiness probe
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
  CMD curl -f http://localhost:${PORT:-8080}/actuator/health/readiness || exit 1

# Launch container with signal forwarding for graceful shutdown
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/extracted/app.jar --server.port=${PORT}"]
