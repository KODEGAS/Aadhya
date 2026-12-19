FROM maven:3.9.12-eclipse-temurin-25 AS build

WORKDIR /workspace
COPY apps/maternal-clinical/pom.xml ./pom.xml
COPY apps/maternal-clinical/src ./src
RUN mvn -B -DskipTests package

FROM eclipse-temurin:25-jre-noble

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system adhya \
    && useradd --system --gid adhya --home-dir /app adhya

WORKDIR /app
COPY --from=build --chown=adhya:adhya /workspace/target/maternal-clinical-0.1.0-SNAPSHOT.jar ./app.jar

USER adhya
EXPOSE 8082
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
