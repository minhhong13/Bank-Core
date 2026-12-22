FROM maven:3.9-eclipse-temurin-25 AS build

WORKDIR /workspace
COPY pom.xml ./
COPY src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:25-jre-alpine AS runtime

RUN addgroup -S bankcore && adduser -S bankcore -G bankcore
WORKDIR /app
COPY --from=build --chown=bankcore:bankcore /workspace/target/bankcore-backend-*-exec.jar /app/app.jar
USER bankcore

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
