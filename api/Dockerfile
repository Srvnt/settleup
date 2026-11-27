# Build stage: compile and unpack the Spring Boot jar for faster startup.
FROM eclipse-temurin:27-jdk AS build
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN ./mvnw -B -q dependency:go-offline
COPY src src
RUN ./mvnw -B -q package -DskipTests \
 && java -Djarmode=tools -jar target/settleup-api-*.jar extract --destination /out

# Runtime stage: JRE only, non-root.
FROM eclipse-temurin:27-jre
RUN useradd --system --uid 10001 settleup
WORKDIR /app
COPY --from=build /out/ ./
USER settleup
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "settleup-api-1.0.0.jar"]
