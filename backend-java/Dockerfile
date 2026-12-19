ARG REGISTRY=docker.io
FROM ${REGISTRY}/library/maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml .
COPY src src
RUN --mount=type=cache,target=/root/.m2 mvn -B -DskipTests package
FROM ${REGISTRY}/library/eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S back2you && adduser -S back2you -G back2you && mkdir /app/uploads && chown back2you:back2you /app/uploads
COPY --from=build /workspace/target/lost-found-business-0.1.0-SNAPSHOT.jar /app/app.jar
USER back2you
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=15s --start-period=600s --retries=10 CMD wget -q -O- http://127.0.0.1:8080/api/v1/health | grep -q '"status":"ok"' || exit 1
ENTRYPOINT ["java","-Djava.awt.headless=true","-jar","/app/app.jar"]

