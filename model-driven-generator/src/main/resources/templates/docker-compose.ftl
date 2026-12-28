<#-- a broker only when something in the system sends or reads messages -->
<#assign broker = usesBroker!true>
<#if composeProject??>
# The system's own Compose project, from the project id: without it Compose would name it after
# this folder, and two systems generated into folders of the same name would share containers
# and volumes. COMPOSE_PROJECT_NAME (in the environment or in .env, where `mvn modux:deploy` pins
# a stack deployed before this name existed) overrides it.
name: ${composeProject}

</#if>
# Postgres<#if broker> and Kafka are<#else> is</#if> reached inside this network only, so nothing clashes with what the machine
# already runs on the same ports. To reach <#if broker>them<#else>it</#if> from the host (a service run from the IDE, a SQL client):
#   docker compose -f docker-compose.yml -f docker-compose.host-ports.yml up -d
services:
<#list project.services as svc>
  ${svc.name?lower_case?replace("[^a-z0-9]","-",'r')}:
    build:
      context: ./${svc.name?lower_case?replace("[^a-z0-9]","-",'r')}
<#if !(composeShells![])?has_content && !localPermissions>
    ports:
      - "${(svc.port!8080)?c}:${(svc.port!8080)?c}"
<#if (grpcPorts[svc.name])??>
      - "${grpcPorts[svc.name]?c}:${grpcPorts[svc.name]?c}"
</#if>
</#if>
    # until postgres<#if broker> and kafka answer<#else> answers</#if>, a service fails to start: compose starts it again
    restart: on-failure
    environment:
      SPRING_PROFILES_ACTIVE: docker
      # signs the system's single login (ModuxAuthCookie), the same in every service: from .env
      MODUX_AUTH_SECRET: ${r"${"}MODUX_AUTH_SECRET:?MODUX_AUTH_SECRET is not set (run mvn modux:generate, which writes it into .env)${r"}"}
<#if scaffoldUsers!false>
      # the scaffold users' passwords (one user per role): from .env
<#list rolePasswordEnvs as v>
      ${v}: ${r"${"}${v}:?${v} is not set (run mvn modux:generate, which writes it into .env)${r"}"}
</#list>
</#if>
      SPRING_DATASOURCE_URL: jdbc:postgresql://postgres:5432/${svc.name?lower_case?replace("[^a-z0-9]","_",'r')}
      SPRING_DATASOURCE_USERNAME: user_app
      SPRING_DATASOURCE_PASSWORD: user_password
<#if broker>
      SPRING_KAFKA_BOOTSTRAP_SERVERS: kafka:9092
      # this machine's broker: the binder creates the topics (a production broker provisions them)
      MODUX_KAFKA_AUTO_CREATE_TOPICS: "true"
</#if>
<#if avro!false>
      # AVRO events: their schemas in the registry (Apicurio, Confluent-compatible API)
      MODUX_EVENTS_SCHEMA_REGISTRY_URL: http://schema-registry:8080/apis/ccompat/v7
</#if>
<#if mail!false>
      MAIL_HOST: mailpit
      MAIL_PORT: "1025"
<#list notifyRoles![] as r>
      # who the notifications to ${r} go to (comma-separated); locally, a mailbox in Mailpit
      NOTIFY_${r}: ${r"${"}NOTIFY_${r}:-${r?lower_case}@${project.name?lower_case?replace("[^a-z0-9]","",'r')}.local}
</#list>
</#if>
<#if procesos??>
      # the workflow engine calls the use cases as user «${project.systemUser!"sistema"}» (role SYSTEM) with this password
      MODUX_SYSTEM_PASSWORD: ${r"${"}MODUX_SYSTEM_PASSWORD:?MODUX_SYSTEM_PASSWORD is not set (run mvn modux:generate, which writes it into .env)${r"}"}
</#if>
<#list contentStores![] as c>
      ${c.env}_ENDPOINT: http://content-store:8333
</#list>
<#list (gatewayEnvs[svc.name]![]) as ge>
      ${ge.envName}: ${ge.url}
</#list>
<#-- where its siblings answer: a use case may call another service's over REST -->
<#list project.services?filter(o -> o.name != svc.name) as o>
      ${o.name?upper_case?replace("[^A-Z0-9]","_",'r')}_URL: http://${o.name?lower_case?replace("[^a-z0-9]","-",'r')}:${(o.port!8080)?c}
</#list>
<#if localPermissions && !authorization.externalGateway>
      MODUX_PERMISSIONS_JWKS: http://gateway:8088/.well-known/permissions/jwks.json
</#if>
<#if localIdp??>
      # the browser meets keycloak at localhost:8080 (the tokens' issuer); the service, inside the network
      MODUX_IDP_BACKCHANNEL: http://keycloak:8080/realms/${localIdp.realm}
</#if>
<#if jwtAudiences?? && jwtAudiences[svc.name]??>
      # only tokens meant for this service (its client in the audience: a person's from the system's
      # login, or one exchanged for it, e.g. by Baton's api-mcp on behalf of a person)
      SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_AUDIENCES: ${r"${"}${svc.name?upper_case?replace("[^A-Z0-9]","_",'r')}_JWT_AUDIENCES:-${jwtAudiences[svc.name]}${r"}"}
</#if>
<#-- where the external systems it calls answer: override with the variable of the same name -->
<#list (externalUrls![]) as x>
      ${x.envName}: ${r"${"}${x.envName}:-${x.url}${r"}"}
</#list>
<#if (svc.outboxEncryptionEnabled)!false>
      MODUX_OUTBOX_KEYRING: /run/modux/outbox-keyring.json
</#if>
<#if (svc.kafkaEncryptionEnabled)!false>
      MODUX_WIRE_KEYRING: /run/modux/wire-keyring.json
      # this machine's broker has no TLS: allowed here only, everywhere else the service refuses it
      KAFKA_SECURITY_PROTOCOL: PLAINTEXT
      MODUX_WIRE_ALLOW_PLAINTEXT: "true"
</#if>
<#if ((svc.outboxEncryptionEnabled)!false) || ((svc.kafkaEncryptionEnabled)!false)>
    volumes:
</#if>
<#if (svc.outboxEncryptionEnabled)!false>
      # the keys that encrypt its pending events: a file of this service only, kept out of the repository
      - type: bind
        source: ${r"${"}${svc.name?upper_case?replace("[^A-Z0-9]","_",'r')}_OUTBOX_KEYRING:?${svc.name?upper_case?replace("[^A-Z0-9]","_",'r')}_OUTBOX_KEYRING is not set (absolute path of the outbox keyring of ${svc.name}, readable by user 10001)${r"}"}
        target: /run/modux/outbox-keyring.json
        read_only: true
        bind: {create_host_path: false}
</#if>
<#if (svc.kafkaEncryptionEnabled)!false>
      # the keys of the Kafka values: the same file for every service that writes or reads them
      - type: bind
        source: ${r"${"}MODUX_WIRE_KEYRING:?MODUX_WIRE_KEYRING is not set (absolute path of the Kafka keyring, readable by user 10001)${r"}"}
        target: /run/modux/wire-keyring.json
        read_only: true
        bind: {create_host_path: false}
</#if>
<#-- a legacy table a projection polls: where it is and who reads it, from the environment -->
<#list (externalJdbcEnvs![]) as j>
      ${j}: ${r"${"}${j}:-${r"}"}
</#list>
<#if (externalUrls![])?has_content || (externalJdbcEnvs![])?has_content>
    extra_hosts:
      - "host.docker.internal:host-gateway"
</#if>
    depends_on:
      postgres-databases:
        condition: service_completed_successfully
<#if broker>
      kafka:
        condition: service_started
</#if>
<#if avro!false>
      schema-registry:
        condition: service_started
</#if>

</#list>
<#if (composeShells![])?has_content || (localPermissions && !authorization.externalGateway)>
<#if localPermissions>
  # the front door, http://localhost:8088: it checks who comes in and signs what they may do for each service
<#else>
  # the front door: shell and remote apps, entered at http://localhost:8088
</#if>
  gateway:
    build:
      context: ./gateway
    ports:
      - "8088:8088"
    environment:
      MODUX_AUTH_SECRET: ${r"${"}MODUX_AUTH_SECRET:?MODUX_AUTH_SECRET is not set (run mvn modux:generate, which writes it into .env)${r"}"}
<#list project.services as svc>
      ${svc.name?upper_case?replace("[^A-Z0-9]","_",'r')}_URL: http://${svc.name?lower_case?replace("[^a-z0-9]","-",'r')}:${(svc.port!8080)?c}
</#list>
<#list composeShells as sh>
      SHELL_URL: http://${sh}:8100
</#list>
<#if localPermissions>
      # on this machine it signs with a key of its own; anywhere else, MODUX_PERMISSIONS_SIGNING_KEY=file:/… and no local profile
      SPRING_PROFILES_ACTIVE: ${r"${MODUX_GATEWAY_PROFILES:-local}"}
      MODUX_PERMISSION_READER_SECRET: ${r"${MODUX_PERMISSION_READER_SECRET:?MODUX_PERMISSION_READER_SECRET is not set (run mvn modux:generate, which writes it into .env)}"}
      MODUX_ACCESS_URL: <#if accessHost??>http://${accessHost}<#else>${r"${MODUX_ACCESS_URL:-"}${authorization.accessUrl?replace("localhost", "host.docker.internal")?replace("127.0.0.1", "host.docker.internal")}}</#if>
      MODUX_IDP_BACKCHANNEL: <#if localIdp??>http://keycloak:8080/realms/${localIdp.realm}<#else>${r"${MODUX_IDP_BACKCHANNEL:-"}${authorization.providerIssuer?replace("//localhost", "//host.docker.internal")?replace("//127.0.0.1", "//host.docker.internal")}}</#if>
</#if>
<#if catalogApp??>
      ${catalogApp.name?upper_case?replace("-","_")}_URL: http://${catalogApp.name}:${catalogApp.port?c}
</#if>
<#if procesos?? && procesos.formsImage??>
      FORMS_URL: http://formularios:8106
</#if>
<#if localPermissions>
    extra_hosts:
      - "host.docker.internal:host-gateway"
</#if>
<#list composeShells as sh>

  ${sh}:
    build:
      context: ./${sh}
    environment:
      MATEU_SELF_BASE_URL: http://gateway:8088
      MODUX_AUTH_SECRET: ${r"${"}MODUX_AUTH_SECRET:?MODUX_AUTH_SECRET is not set (run mvn modux:generate, which writes it into .env)${r"}"}
<#if scaffoldUsers!false>
<#list rolePasswordEnvs as v>
      ${v}: ${r"${"}${v}:?${v} is not set (run mvn modux:generate, which writes it into .env)${r"}"}
</#list>
</#if>
<#if localIdp??>
      MODUX_IDP_BACKCHANNEL: http://keycloak:8080/realms/${localIdp.realm}
</#if>
</#list>

</#if>
<#if catalogApp??>
  # The IDP catalogue: what the system offers and how it is built, read-only, from the model<#if (composeShells![])?has_content>
  # (a menu of the shell, through the gateway)<#else> — http://localhost:${catalogApp.port?c}/${catalogApp.name}</#if>
  ${catalogApp.name}:
    build:
      context: ./${catalogApp.name}
<#if catalogApp.secured!false>
    environment:
      # the system's single login: the catalogue reads the same signed cookie
      MODUX_AUTH_SECRET: ${r"${"}MODUX_AUTH_SECRET:?MODUX_AUTH_SECRET is not set (run mvn modux:generate, which writes it into .env)${r"}"}
<#if !(composeShells![])?has_content && (project.services![])?has_content>
      # no shell: sign in on a service (the login cookie is this host's, whatever the port), then come back
      MODUX_LOGIN_URL: http://localhost:${(project.services[0].port!8080)?c}/login
</#if>
</#if>
<#if !(composeShells![])?has_content>
    ports:
      - "${catalogApp.port?c}:${catalogApp.port?c}"
</#if>

</#if>
<#if procesos??>
  # The model's workflows run on EventConductor's orchestrator, as is: the definitions and its
  # configuration (topics, connections to the services) are generated into ./procesos. Its console
  # answers at http://localhost:8105 (user admin). EC_ORCHESTRATOR_IMAGE runs another build.
  procesos:
    image: ${r"${"}EC_ORCHESTRATOR_IMAGE:-${procesos.image}${r"}"}
    restart: on-failure
    labels:
      # the generated definitions it mounts: a new hash recreates it on the next deploy
      modux.definitions: "${procesos.definitionsHash}"
    environment:
      SERVER_PORT: "8105"
      WORKFLOW_MODE: kafka
      WORKFLOW_PERSISTENCE: jpa
      KAFKA_BROKERS: kafka:9092
      DB_URL: jdbc:postgresql://postgres:5432/procesos
      DB_USERNAME: user_app
      DB_PASSWORD: user_password
      DDL_AUTO: update
      WORKFLOW_DEFINITIONS_DIRS: /workflows
      SPRING_CONFIG_ADDITIONAL_LOCATION: optional:file:/config/
      SECURITY_USER: admin
      SECURITY_PASSWORD: ${r"${"}EC_ADMIN_PASSWORD:?EC_ADMIN_PASSWORD is not set (run mvn modux:generate, which writes it into .env)${r"}"}
      MODUX_SYSTEM_PASSWORD: ${r"${"}MODUX_SYSTEM_PASSWORD:?MODUX_SYSTEM_PASSWORD is not set (run mvn modux:generate, which writes it into .env)${r"}"}
<#list procesos.connections as c>
      ${c.envName}: ${c.url}
</#list>
<#if workflowAgents??>
      # a step done by an agent (AGENT): the agents Baton publishes, read as its workflow client
      WORKFLOW_AGENTS_CATALOGUE_URL: ${r"${"}BATON_WORKFLOW_AGENTS_URL:-http://baton-control-plane:8110/internal/workflow-agents${r"}"}
      WORKFLOW_AGENTS_TOKEN_URI: ${r"${"}BATON_TOKEN_URI:-${workflowAgents.tokenUri}${r"}"}
      WORKFLOW_AGENTS_CLIENT_ID: ${r"${"}BATON_WORKFLOW_CLIENT_ID:-workflow-agent-executor${r"}"}
<#if batonClients!false>
      WORKFLOW_AGENTS_CLIENT_SECRET: ${r"${"}BATON_WORKFLOW_CLIENT_SECRET:?BATON_WORKFLOW_CLIENT_SECRET is not set (run mvn modux:generate, which writes it into .env)${r"}"}
<#else>
      # Baton's development secret by default — set BATON_WORKFLOW_CLIENT_SECRET anywhere but this machine
      WORKFLOW_AGENTS_CLIENT_SECRET: ${r"${"}BATON_WORKFLOW_CLIENT_SECRET:-dev-workflow-agent-executor-secret${r"}"}
</#if>
</#if>
    volumes:
      - ./procesos/workflows:/workflows:ro
      - ./procesos/config:/config:ro
    ports:
      - "127.0.0.1:8105:8105"
    depends_on:
      postgres-databases:
        condition: service_completed_successfully
<#if (procesos.destinations![])?has_content>
      procesos-topics:
        condition: service_completed_successfully
<#else>
      kafka:
        condition: service_started
</#if>

<#if (procesos.destinations![])?has_content>
  # The topics the workflows start on or wait for, created before the engine subscribes: a topic
  # that does not exist yet is joined only after its first event, and the engine starts a new group
  # at the end of a topic (it does not replay history), so that first event would be lost.
  procesos-topics:
    image: confluentinc/cp-kafka:7.6.1
    depends_on:
      kafka:
        condition: service_started
    entrypoint: ["sh", "-c"]
    command:
      - |
        until kafka-topics --bootstrap-server kafka:9092 --list > /dev/null 2>&1; do sleep 1; done
<#list procesos.destinations as d>
        kafka-topics --bootstrap-server kafka:9092 --create --if-not-exists --topic ${d.topic} --partitions 1 --replication-factor 1
</#list>

</#if>
<#if procesos.formsImage??>
  # The people's tasks: EventConductor's forms app, with the forms of the human steps generated
  # into ./procesos/forms. Only behind the gateway (/_forms, the shell's «Tareas»), which tells it
  # who is signed in; that is why its own login is off and the forwarded identity is trusted.
  # Never publish its port: reached only through the gateway, which signs who is signed in.
  formularios:
    image: ${r"${"}EC_FORMS_IMAGE:-${procesos.formsImage}${r"}"}
    restart: on-failure
    labels:
      modux.definitions: "${procesos.definitionsHash}"
    environment:
      SERVER_PORT: "8106"
      WORKFLOW_MODE: kafka
      WORKFLOW_PERSISTENCE: jpa
      FORMS_PERSISTENCE: jpa
      KAFKA_BROKERS: kafka:9092
      DB_URL: jdbc:postgresql://postgres:5432/procesos
      DB_USERNAME: user_app
      DB_PASSWORD: user_password
      DDL_AUTO: update
      FORMS_DEFINITIONS_DIRS: /forms
      SECURITY_ENABLED: "false"
      WORKFLOW_SECURITY_TRUST_FORWARDED_TOKEN: "true"
    volumes:
      - ./procesos/forms:/forms:ro
    depends_on:
      postgres-databases:
        condition: service_completed_successfully
      kafka:
        condition: service_started

</#if>
</#if>
<#if localIdp??>
  # the model's identity provider, on this machine: its realm (roles, one user per role, the
  # clients of the shell and the apps) is imported from ./keycloak on start
  keycloak:
    # 26.2+: standard token exchange (Baton acting on behalf of a person)
    image: quay.io/keycloak/keycloak:26.4
    command: start-dev --import-realm
    ports:
      - "127.0.0.1:8080:8080"
    environment:
      KC_BOOTSTRAP_ADMIN_USERNAME: admin
      KC_BOOTSTRAP_ADMIN_PASSWORD: admin
      # one issuer whoever asks: the browser at localhost, the services at keycloak:8080
      KC_HOSTNAME: http://localhost:8080
      KC_HOSTNAME_BACKCHANNEL_DYNAMIC: "true"
<#if localPermissions>
<#list ["MODUX_USER_ADMIN_PASSWORD", "MODUX_PERMISSION_READER_SECRET", "MODUX_CATALOG_PUBLISHER_SECRET", "MODUX_PROVISIONER_SECRET"] as v>
      ${v}: ${r"${"}${v}:?${v} is not set (run mvn modux:generate, which writes it into .env)${r"}"}
</#list>
</#if>
      # the realm's users' passwords<#if batonClients!false> and its confidential clients' secrets</#if>, read by the realm import: from .env
<#list rolePasswordEnvs![] as v>
      ${v}: ${r"${"}${v}:?${v} is not set (run mvn modux:generate, which writes it into .env)${r"}"}
</#list>
<#if batonClients!false>
<#list ["BATON_AGENT_CLIENT_SECRET", "BATON_API_MCP_CLIENT_SECRET", "BATON_WORKFLOW_CLIENT_SECRET"] as v>
      ${v}: ${r"${"}${v}:?${v} is not set (run mvn modux:generate, which writes it into .env)${r"}"}
</#list>
</#if>
    volumes:
      - ./keycloak:/opt/keycloak/data/import:ro

</#if>
  postgres:
    image: postgres:16-alpine
    environment:
      POSTGRES_USER: user_app
      POSTGRES_PASSWORD: user_password
    volumes:
      - postgres_data:/var/lib/postgresql/data
      # One database per service, created on first boot by the generated init script.
      - ./postgres-init:/docker-entrypoint-initdb.d:ro

  # The init script runs on the volume's first boot only: a service added later would find no
  # database. This one-shot creates whichever is missing on every start.
  postgres-databases:
    image: postgres:16-alpine
    depends_on:
      - postgres
    environment:
      PGHOST: postgres
      PGUSER: user_app
      PGPASSWORD: user_password
      PGDATABASE: postgres
    entrypoint: ["sh", "-c"]
    command:
      - |
        until pg_isready -q; do sleep 1; done
<#assign dbs = project.services?map(s -> s.name?lower_case?replace("[^a-z0-9]","_",'r'))>
<#if procesos??><#assign dbs = dbs + ["procesos"]></#if>
<#list dbs as db>
        psql -tAc "SELECT 1 FROM pg_database WHERE datname = '${db}'" | grep -q 1 || psql -c "CREATE DATABASE ${db}"
</#list>

<#if mail!false>
  # Local email: every email the system sends lands here — http://localhost:8025
  mailpit:
    image: axllent/mailpit:v1.21
    ports:
      - "127.0.0.1:8025:8025"

</#if>
<#if (contentStores![])?has_content>
  # Local content store (files, images, videos): SeaweedFS, S3-compatible, on this machine only.
  # Everything but its S3 port stays inside the container.
  content-store:
    image: chrislusf/seaweedfs:4.59
    ports:
      - "127.0.0.1:8333:8333"
    environment:
      ACCESS_KEY: modux
      SECRET_KEY: modux-local
    entrypoint: ["sh", "-c"]
    command:
      - |
        printf '{"identities":[{"name":"modux","credentials":[{"accessKey":"%s","secretKey":"%s"}],"actions":["Admin","Read","Write","List","Tagging"]}]}' "$$ACCESS_KEY" "$$SECRET_KEY" > /tmp/s3.json && exec weed server -dir=/data -ip=127.0.0.1 -ip.bind=127.0.0.1 -s3 -s3.ip.bind=0.0.0.0 -s3.config=/tmp/s3.json
    volumes:
      - content_data:/data

</#if>
<#if broker>
  zookeeper:
    image: confluentinc/cp-zookeeper:7.6.1
    environment:
      ZOOKEEPER_CLIENT_PORT: 2181
      ZOOKEEPER_TICK_TIME: 2000
</#if>

<#if avro!false>
  # the schema registry of the AVRO events: Apicurio (Apache-2.0), Confluent-compatible API at
  # /apis/ccompat/v7; its UI and native API at http://localhost:8085. It keeps the schemas in the
  # same Kafka as the messages that need them, and refuses one that cannot read what is there
  schema-registry:
    image: apicurio/apicurio-registry:3.0.6
    ports:
      - "127.0.0.1:8085:8080"
    environment:
      APICURIO_CCOMPAT_LEGACY_ID_MODE_ENABLED: "true"
      APICURIO_STORAGE_KIND: kafkasql
      APICURIO_KAFKASQL_BOOTSTRAP_SERVERS: kafka:9092
      APICURIO_RULES_GLOBAL_COMPATIBILITY: BACKWARD
    depends_on:
      - kafka
    # it exits while Kafka does not answer yet
    restart: on-failure

</#if>
<#if changeCapture??>
  # Kafka Connect with Debezium: it reads the log of each external database and publishes every
  # change of the tables in ./cdc. Where each database is and who reads it, from the environment
  # (that user needs to be allowed to replicate; Postgres, besides, wal_level=logical)
  cdc:
    image: quay.io/debezium/connect:3.0
    restart: on-failure
    environment:
      BOOTSTRAP_SERVERS: kafka:9092
      GROUP_ID: cdc
      CONFIG_STORAGE_TOPIC: cdc.connect.configs
      OFFSET_STORAGE_TOPIC: cdc.connect.offsets
      STATUS_STORAGE_TOPIC: cdc.connect.status
      CONNECT_CONFIG_PROVIDERS: env
      CONNECT_CONFIG_PROVIDERS_ENV_CLASS: org.apache.kafka.common.config.provider.EnvVarConfigProvider
<#list changeCapture.envs as e>
      ${e}: ${r"${"}${e}:-${r"}"}
</#list>
    extra_hosts:
      - "host.docker.internal:host-gateway"
    depends_on:
      kafka:
        condition: service_started

  # leaves each connector as ./cdc says, the first time and every time it changes
  cdc-connectors:
    image: curlimages/curl:8.10.1
    restart: on-failure
    volumes:
      - ./cdc:/cdc:ro
    entrypoint: ["sh", "-c"]
    command:
      - |
        until curl -sf http://cdc:8083/connectors > /dev/null; do sleep 2; done
<#list changeCapture.connectors as c>
        curl -sS --fail-with-body -X PUT -H "Content-Type: application/json" --data @/cdc/${c}.json http://cdc:8083/connectors/${c}/config || exit 1
</#list>
    depends_on:
      cdc:
        condition: service_started

</#if>
<#if broker>
  kafka:
    image: confluentinc/cp-kafka:7.6.1
    depends_on:
      - zookeeper
    # The broker exits if zookeeper is not answering yet (a loaded machine) or still holds its
    # previous registration; it comes up on a later attempt, and everything else waits for it.
    restart: on-failure
    # Dual listener: services inside the compose network reach the broker at kafka:9092;
    # apps running on the host (local profile) use localhost:29092 — the advertised
    # address of each listener must be resolvable by ITS clients or they hang after the
    # first metadata response. docker-compose.host-ports.yml publishes the latter.
    environment:
      KAFKA_BROKER_ID: 1
      KAFKA_ZOOKEEPER_CONNECT: zookeeper:2181
      KAFKA_LISTENERS: PLAINTEXT://0.0.0.0:9092,PLAINTEXT_HOST://0.0.0.0:29092
      KAFKA_ADVERTISED_LISTENERS: PLAINTEXT://kafka:9092,PLAINTEXT_HOST://localhost:29092
      KAFKA_LISTENER_SECURITY_PROTOCOL_MAP: PLAINTEXT:PLAINTEXT,PLAINTEXT_HOST:PLAINTEXT
      KAFKA_INTER_BROKER_LISTENER_NAME: PLAINTEXT
      KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR: 1
</#if>

volumes:
<#if (contentStores![])?has_content>
  content_data:
</#if>
  postgres_data:
