# Imagen runtime de modux. El jar se construye en el HOST:
#
#   mvn -f model-driven-generator/pom.xml package -DskipTests
#   docker build -t modux:dev .
#
# (install.sh --docker hace ambas cosas.)
FROM eclipse-temurin:25-jre@sha256:daac5882d913911e9e6a8636545b89fa774963a97a2f18f57825d288246ff15a
LABEL org.opencontainers.image.title="modux" \
      org.opencontainers.image.description="Model-driven editor & generator — la spec YAML que se convierte en código"
# git: los repositorios de tipo GIT se clonan dentro del contenedor
RUN apt-get update && apt-get install -y --no-install-recommends git && rm -rf /var/lib/apt/lists/* \
    && mkdir -p /data && groupadd -r -g 1001 modux && useradd -r -u 1001 -g 1001 modux && chown -R 1001:1001 /data
WORKDIR /app
# /app es de root y de solo lectura para el usuario de ejecución: el proceso no puede reescribir
# su propio jar ni su entrypoint. Solo /data (el home) es suyo.
COPY --chown=root:root --chmod=0644 model-driven-generator/target/*-exec.jar /app/modux.jar
COPY --chown=root:root --chmod=0755 docker/entrypoint.sh /app/entrypoint.sh
# el directorio de trabajo es escribible (scratch .dev del modelo por defecto): /data, no /app
WORKDIR /data
USER modux
# /data persiste el home de modux (catálogo de repositorios, checkouts)
VOLUME /data
# Inside the container the server must listen on every interface; publish it as 127.0.0.1:8192:8192
# on a workstation. Bound beyond loopback, the server requires MODUX_EDITOR_TOKEN (at least 24
# characters) and does not hand it out at /session: the page hosting the editor gets it from its
# token attribute, a #token=… fragment in its URL, or the person typing it when asked.
ENV MODUX_BIND_ADDRESS=0.0.0.0
EXPOSE 8192
ENTRYPOINT ["/app/entrypoint.sh"]
