# Build stage: compiles the service with its own Maven Wrapper. Tests run in CI, not in the image build.
FROM eclipse-temurin:25.0.5.1_2-jdk-noble AS build
WORKDIR /workspace
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline
COPY src/ src/
RUN ./mvnw -B -q package -DskipTests && cp target/search-service-*.jar app.jar

# Runtime stage: pinned JRE base, non-root user, heap capped at 224 MB (NFR16.1).
# The JVM uses up to about 240 MB more outside the heap, and both must fit in the 512 MB of the container.
FROM eclipse-temurin:25.0.5.1_2-jre-noble
RUN groupadd --system --gid 10001 skyroute && useradd --system --uid 10001 --gid skyroute --no-create-home skyroute
WORKDIR /app
COPY --from=build --chown=skyroute:skyroute /workspace/app.jar /app/app.jar
USER skyroute:skyroute
EXPOSE 8081 9081
ENV SPRING_PROFILES_ACTIVE=local
ENTRYPOINT ["java", "-Xmx224m", "-XX:+ExitOnOutOfMemoryError", "-jar", "/app/app.jar"]
