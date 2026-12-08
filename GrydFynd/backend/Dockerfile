# Stage 1: Build JAR with Maven & Java 21
FROM maven:3.9.9-eclipse-temurin-21-alpine AS build
WORKDIR /app

COPY pom.xml .
RUN mvn -B dependency:go-offline

COPY src ./src
RUN mvn -B clean package -DskipTests

# Stage 2: Run with minimal JRE + 512 MB free-tier memory tuning
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

COPY --from=build /app/target/grydfynd-backend-*.jar app.jar
RUN mkdir -p /app/data/financial-documents

EXPOSE 8080

ENTRYPOINT ["sh", "-c", "java -Xmx350m -Xms128m -XX:+UseSerialGC -Dserver.port=${PORT:-8080} -jar app.jar"]
