# syntax=docker/dockerfile:1
# Runtime image for the ${javaComment(title)}. The jar is built outside the image (`mvn package`),
# which is what `mvn modux:deploy` does before building it.
FROM eclipse-temurin:21-jre
WORKDIR /app
# a fixed, numeric non-root user: Kubernetes checks runAsNonRoot against it (runAsUser 10001)
RUN groupadd --system --gid 10001 app && useradd --system --uid 10001 --gid app --no-create-home app
COPY ${jar} /app/app.jar
USER 10001:10001
ENV JAVA_OPTS="-XX:MaxRAMPercentage=70"
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app/app.jar"]
