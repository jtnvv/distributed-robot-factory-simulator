# syntax=docker/dockerfile:1

ARG SERVICE_DIR=fr.tp.slr201.projects.robotsim.service.simulation

FROM maven:3.9-eclipse-temurin-17 AS build
ARG SERVICE_DIR
WORKDIR /build

COPY ${SERVICE_DIR}/pom.xml ${SERVICE_DIR}/pom.xml
COPY libs/graph.jar libs/canvas-viewer.jar libs/
RUN --mount=type=cache,target=/root/.m2 \
    mvn -q -f ${SERVICE_DIR}/pom.xml dependency:go-offline -B || true

COPY src src
COPY ${SERVICE_DIR}/src ${SERVICE_DIR}/src
RUN --mount=type=cache,target=/root/.m2 \
    mvn -q -f ${SERVICE_DIR}/pom.xml -B -DskipTests package \
 && mvn -q -f ${SERVICE_DIR}/pom.xml -B dependency:copy-dependencies \
        -DincludeScope=runtime -DoutputDirectory=/out/lib \
 && cp -r ${SERVICE_DIR}/target/classes /out/classes \
 && cp ${SERVICE_DIR}/target/*-SNAPSHOT.jar /out/simulation.jar \
 && cp libs/*.jar /out/lib/

FROM eclipse-temurin:17-jre AS runtime
WORKDIR /app
COPY --from=build /out/classes classes
COPY --from=build /out/lib lib
ENV CLASSPATH=/app/classes:/app/lib/*
WORKDIR /data

FROM runtime AS persistence
EXPOSE 8888
CMD ["java", "fr.tp.inf112.projects.robotsim.app.FactoryPersistenceServer"]

FROM eclipse-temurin:17-jre AS simulation
WORKDIR /app
COPY --from=build /out/simulation.jar simulation.jar
EXPOSE 8080
CMD ["java", "-jar", "/app/simulation.jar"]

FROM runtime AS gui
RUN apt-get update \
 && apt-get install -y --no-install-recommends \
      libxext6 libxrender1 libxtst6 libxi6 libfreetype6 fontconfig fonts-dejavu-core \
 && rm -rf /var/lib/apt/lists/*
CMD ["java", "fr.tp.inf112.projects.robotsim.app.SimulatorApplication"]
