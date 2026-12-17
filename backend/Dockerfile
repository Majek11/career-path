FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
COPY . .
RUN sh mvnw -B -ntp -DskipTests package
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/workspace-1.0.jar app.jar
USER 10001
ENTRYPOINT ["java","-jar","app.jar"]
