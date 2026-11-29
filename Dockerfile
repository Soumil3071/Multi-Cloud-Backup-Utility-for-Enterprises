# ---- Build stage: compile the WAR with Maven ----
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
# config.properties is excluded by .dockerignore; all config comes from env vars at runtime
RUN mvn -q -B clean package -DskipTests

# ---- Runtime stage: Tomcat 10.1 on JDK 17 ----
FROM tomcat:10.1-jdk17
RUN rm -rf /usr/local/tomcat/webapps/*
COPY --from=build /app/target/multicloud-backup.war /usr/local/tomcat/webapps/ROOT.war
COPY docker-entrypoint.sh /usr/local/bin/docker-entrypoint.sh
RUN sed -i 's/\r$//' /usr/local/bin/docker-entrypoint.sh && chmod +x /usr/local/bin/docker-entrypoint.sh

# Persistent data (mount a Railway volume at /data so staged files survive redeploys)
ENV DATA_DIR=/data \
    STAGING_DIR=/data/staging \
    GOOGLE_TOKENS_DIR=/data/tokens \
    GOOGLE_CLIENT_SECRET_PATH=/data/client_secret.json
WORKDIR /usr/local/tomcat
EXPOSE 8080
ENTRYPOINT ["/usr/local/bin/docker-entrypoint.sh"]
CMD ["catalina.sh", "run"]
