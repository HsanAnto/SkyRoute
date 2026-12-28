# Maven downloads to start from: empty here, and replaced in CI by the ones it has cached (.github/e2e-build.yml).
FROM scratch AS maven-downloads

# Build stage: compiles the service with its own Maven Wrapper. Tests run in CI, not in the image build.
FROM eclipse-temurin:25.0.5.1_2-jdk-noble AS build
WORKDIR /workspace
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/ src/
# Downloads are kept in a BuildKit cache between builds, one per service, because Maven does not share it safely.
RUN --mount=type=cache,id=skyroute-search-service-m2,target=/root/.m2 \
    --mount=type=bind,from=maven-downloads,target=/maven-downloads \
    cp -Ru /maven-downloads/. /root/.m2/ \
    && chmod +x mvnw \
    && ./mvnw -B -q package -DskipTests \
    && cp target/search-service-*.jar app.jar

# Runtime stage: pinned JRE base, non-root user, heap capped at 384 MB (NFR16.1).
# The JVM uses up to about 240 MB more outside the heap, and both must fit in the 832 MB of the container. The memory
# allocator of the C library keeps more on top, in pools whose number grows with the processors: with 20 of them the
# service filled a container of 704 MB in the load test. MALLOC_ARENA_MAX=2 keeps that part small.
FROM eclipse-temurin:25.0.5.1_2-jre-noble
RUN groupadd --system --gid 10001 skyroute && useradd --system --uid 10001 --gid skyroute --no-create-home skyroute
WORKDIR /app
COPY --from=build --chown=skyroute:skyroute /workspace/app.jar /app/app.jar
USER skyroute:skyroute
EXPOSE 8081 9081
ENV SPRING_PROFILES_ACTIVE=local
ENV MALLOC_ARENA_MAX=2
ENTRYPOINT ["java", "-Xmx384m", "-XX:+ExitOnOutOfMemoryError", "-jar", "/app/app.jar"]
