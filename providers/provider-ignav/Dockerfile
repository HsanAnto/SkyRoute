# Maven downloads to start from: empty here, and replaced in CI by the ones it has cached (.github/e2e-build.yml).
FROM scratch AS maven-downloads

# Build stage: compiles the adapter with its own Maven Wrapper. Tests run in CI, not in the image build.
FROM eclipse-temurin:25.0.5.1_2-jdk-noble AS build
WORKDIR /workspace
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/ src/
# Downloads are kept in a BuildKit cache between builds, one per service, because Maven does not share it safely.
RUN --mount=type=cache,id=skyroute-provider-ignav-m2,target=/root/.m2 \
    --mount=type=bind,from=maven-downloads,target=/maven-downloads \
    cp -Ru /maven-downloads/. /root/.m2/ \
    && chmod +x mvnw \
    && ./mvnw -B -q package -DskipTests \
    && cp target/provider-ignav-*.jar app.jar

# Runtime stage: pinned JRE base, non-root user, heap capped at 256 MB (NFR16.1).
# The JVM uses up to about 165 MB more outside the heap, and both must fit in the 512 MB of the container.
FROM eclipse-temurin:25.0.5.1_2-jre-noble
RUN groupadd --system --gid 10001 skyroute && useradd --system --uid 10001 --gid skyroute --no-create-home skyroute
WORKDIR /app
COPY --from=build --chown=skyroute:skyroute /workspace/app.jar /app/app.jar
USER skyroute:skyroute
EXPOSE 8091 9091
ENV SPRING_PROFILES_ACTIVE=local
ENTRYPOINT ["java", "-Xmx256m", "-XX:+ExitOnOutOfMemoryError", "-jar", "/app/app.jar"]
