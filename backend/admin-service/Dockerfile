# Build from the backend/ directory:  docker build -f admin-service/Dockerfile -t admin-service .
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY admin-service/pom.xml admin-service/pom.xml
COPY auth-service/pom.xml auth-service/pom.xml
COPY social-service/pom.xml social-service/pom.xml
COPY social-chats-service/pom.xml social-chats-service/pom.xml
COPY api-gateway/pom.xml api-gateway/pom.xml
COPY admin-service/src admin-service/src
RUN mvn -q -pl admin-service -DskipTests package

FROM eclipse-temurin:21-jre
RUN useradd -r -u 1001 app
WORKDIR /app
COPY --from=build /src/admin-service/target/*.jar app.jar
USER app
EXPOSE 8084
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s CMD wget -qO- http://localhost:8084/api/admin/actuator/health | grep -q UP || exit 1
# Configuration comes only from environment variables (see deploy/env/admin-service.env.example).
ENTRYPOINT ["java","-XX:MaxRAMPercentage=75","-jar","app.jar"]
