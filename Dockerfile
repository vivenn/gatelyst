FROM maven:3-eclipse-temurin-25 AS build
ENV MAVEN_OPTS="-Xmx512m"
WORKDIR /src
COPY pom.xml ./
COPY core core
COPY gateway gateway
COPY cli cli
RUN mvn -q -B package -DskipTests \
 && java -Djarmode=tools -jar gateway/target/gatelyst.jar extract --destination /app

# Records what the JVM learns while starting and warming up, so every container starts faster. The recording only
# fits this exact Java version and these files.
FROM eclipse-temurin:25-jre AS record
WORKDIR /app
COPY --from=build /app ./
COPY deploy/record-startup.sh /tmp/
RUN sh /tmp/record-startup.sh

# The check and report commands: docker build --target cli
FROM eclipse-temurin:25-jre AS cli
LABEL org.opencontainers.image.source=https://github.com/vivenn/gatelyst org.opencontainers.image.licenses="Apache-2.0 OR MIT"
COPY --from=build /src/cli/target/gatelyst-cli.jar /app/
RUN useradd --system --no-create-home gatelyst
USER gatelyst
WORKDIR /work
ENTRYPOINT ["java", "-jar", "/app/gatelyst-cli.jar"]

FROM eclipse-temurin:25-jre
LABEL org.opencontainers.image.source=https://github.com/vivenn/gatelyst org.opencontainers.image.licenses="Apache-2.0 OR MIT"
WORKDIR /app
COPY --from=record /app ./
RUN useradd --system --no-create-home gatelyst
USER gatelyst
EXPOSE 8080 9090
# Fewer memory pools, so memory that is freed goes back to the system.
ENV MALLOC_ARENA_MAX=2
# The rest of the memory is for network buffers, threads and compiled code. After running out of memory the process
# stops, so the platform can replace it.
ENTRYPOINT ["java", "-XX:AOTCache=gatelyst.aot", "-XX:MaxRAMPercentage=40", "-XX:MaxDirectMemorySize=64m", \
  "-XX:+ExitOnOutOfMemoryError", "-jar", "gatelyst.jar", "--gatelyst.config-file=/config/gatelyst.yml"]
