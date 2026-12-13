FROM maven:3.9.9-eclipse-temurin-21 AS build
ARG MODULE
COPY . /src
WORKDIR /src
RUN mvn -B -pl "$MODULE" -am package -DskipTests && cp "$MODULE"/target/"$MODULE"-0.1.0-SNAPSHOT.jar /app.jar
RUN mvn -B org.apache.maven.plugins:maven-dependency-plugin:3.8.1:copy -Dartifact=io.opentelemetry.javaagent:opentelemetry-javaagent:2.15.0 -DoutputDirectory=/agent
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app.jar /app/app.jar
COPY --from=build /agent/opentelemetry-javaagent-2.15.0.jar /app/otel.jar
RUN apt-get update && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd -r app && useradd -r -g app app
USER app
ENTRYPOINT ["java","-javaagent:/app/otel.jar","-jar","/app/app.jar"]
