<#assign slug = service.name?lower_case?replace("[^a-z0-9]","-",'r')>
<#assign java = (service.javaVersion!'21')>
# syntax=docker/dockerfile:1
# Runtime image for the ${service.name} service. The jar is built OUTSIDE the image
# (`mvn package` before `docker compose build`): the build needs the developer's local
# Maven repository (io.mateu:* artifacts), which an isolated docker build cannot see.

FROM eclipse-temurin:${java}-jre
WORKDIR /app
# a fixed, numeric non-root user: Kubernetes checks runAsNonRoot against it (runAsUser 10001)
RUN groupadd --system --gid 10001 app && useradd --system --uid 10001 --gid app --no-create-home app
COPY ${slug}-app/target/*.jar /app/app.jar
USER 10001:10001
EXPOSE ${(service.port!8080)?c}
ENV JAVA_OPTS=""
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app/app.jar"]
