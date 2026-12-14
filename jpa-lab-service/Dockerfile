FROM maven:3.9.9-eclipse-temurin-21 AS build
COPY . /src
WORKDIR /src
RUN mvn -B -pl jpa-lab-service -am package -DskipTests && cp jpa-lab-service/target/jpa-lab-service-0.1.0-SNAPSHOT.jar /app.jar
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app.jar /app/app.jar
RUN apt-get update && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd -r app && useradd -r -g app app
USER app
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
