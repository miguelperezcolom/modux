# Ejecutar y desplegar modux

Modux corre en dos mundos con el mismo binario:

- **Local, contra tu disco** — el home (`~/.modux`) cataloga repositorios LOCAL/GIT.
- **Servidor, contra una base de datos** — un repositorio DATABASE (PostgreSQL) y el
  catálogo se siembra solo en el primer arranque.

## Local (instalador)

```bash
./install.sh            # construye el jar y deja el launcher `modux` en ~/.local/bin
modux                   # → http://localhost:8192   (MODUX_PORT / MODUX_HOME para variar)

./install.sh --docker   # variante contenedor: monta ~/.modux como home
```

## Imagen Docker

El jar se construye en el host:

```bash
mvn -f model-driven-generator/pom.xml package -DskipTests
docker build -t modux:dev .

# filesystem:
docker run -p 127.0.0.1:8192:8192 -v ~/.modux:/data/modux-home modux:dev
# contra BD:
docker run -p 127.0.0.1:8192:8192 \
  -e MODUX_BOOTSTRAP_DB='jdbc:postgresql://host:5432/modux' \
  -e MODUX_DB_USER=modux -e MODUX_DB_PASSWORD=… modux:dev
```

## Exposición de la API del editor

| Propiedad (variable de entorno) | Por defecto | Qué hace |
|---|---|---|
| `server.address` (`MODUX_BIND_ADDRESS`) | `127.0.0.1` (la imagen: `0.0.0.0`) | Interfaz en la que escucha el servidor |
| `modux.editor.token` (`MODUX_EDITOR_TOKEN`) | aleatorio en cada arranque | Token de sesión que exige `/modux/editor/**` en la cabecera `X-Modux-Token` (salvo `/version`); se escribe en `<modux.home>/editor.token` |
| `modux.editor.allowed-origins` (`MODUX_EDITOR_ALLOWED_ORIGINS`) | dev server de Vite + orígenes de los webviews del IDE | Orígenes ajenos que pueden llamar a la API (CORS) y pedir el token en `/session` |
| `modux.editor.allowed-hosts` (`MODUX_EDITOR_ALLOWED_HOSTS`) | `localhost,127.0.0.1,[::1]` (el chart: `*`) | Cabeceras `Host` aceptadas (defensa contra DNS rebinding) |

El editor web (`<modux-editor-connected>`) pide el token a `/session` él solo; un script lo lee
de `~/.modux/editor.token`:

```bash
curl -H "X-Modux-Token: $(cat ~/.modux/editor.token)" http://localhost:8192/modux/editor/model
```

## Kubernetes (Helm): modux + PostgreSQL juntos

```bash
cd deploy/chart/modux
helm dependency update
helm install modux . --namespace modux --create-namespace
# BD externa: --set postgresql.enabled=false --set externalDatabase.jdbcUrl=jdbc:postgresql://…
```

La imagen debe ser visible para el cluster (push a tu registry y `--set image.repository=…`;
en k3s local también vale `docker save modux:dev | sudo k3s ctr images import -`).
