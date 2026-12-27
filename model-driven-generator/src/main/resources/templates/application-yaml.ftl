<#assign useFlyway = (project.dbMigrationTool!'Flyway') != 'None'>
server:
    port: ${(service.port!8080)?c}
    # behind the gateway: a redirect (the login) must not name this container's host
    tomcat:
        use-relative-redirects: true
    # the session cookie, like the system's login cookie: not sent with requests other sites make
    servlet:
        session:
            cookie:
                http-only: true
                same-site: lax

spring:
    application:
        name: ${service.name?lower_case?replace(" ","-")}
<#if soap!false>
    # the SOAP border of the exposedAsSoap use cases: /ws, a WSDL per module at /ws/<module>.wsdl
    webservices:
        path: /ws
        servlet:
            init:
                transformWsdlLocations: true
</#if>
<#if grpcPort??>
    # the gRPC border of the exposedAsGrpc use cases (contracts in each module's src/main/proto)
    grpc:
        server:
            port: ${r"${"}GRPC_PORT:${grpcPort?c}${r"}"}
</#if>
<#if mail!false>
    # the email provider (locally, Mailpit: http://localhost:8025 shows what was sent)
    mail:
        host: ${r"${"}MAIL_HOST:localhost${r"}"}
        port: ${r"${"}MAIL_PORT:1025${r"}"}
        username: ${r"${"}MAIL_USERNAME:${r"}"}
        password: ${r"${"}MAIL_PASSWORD:${r"}"}
</#if>
    # A rejected request says why (a business rule's message), not just its status. (Boot 4 reads
    # it here; server.error.* no longer reaches the MVC error controller.)
    web:
        error:
            include-message: always
<#if idp??>
<#assign backchannel = r"${MODUX_IDP_BACKCHANNEL:" + idp.issuer + "}">

    # The model's identity provider (${idp.name}). A person signs in there (OIDC login, a public
    # client with PKCE) and the service then issues the system's own cookie (ModuxAuthCookie),
    # which every service accepts; agents and curl send the IdP's JWT instead (resource server).
    # The browser reaches the IdP at its issuer; the service, at MODUX_IDP_BACKCHANNEL when it
    # sees it under another name (keycloak:8080 inside the compose network). No discovery: the
    # service starts whether or not the IdP answers yet.
    security:
        oauth2:
            resourceserver:
                jwt:
                    # Accept only tokens meant for this service (exchanged for it, e.g. by Baton's
                    # api-mcp on behalf of a person): SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_AUDIENCES=<client>
                    issuer-uri: ${idp.issuer}
                    jwk-set-uri: ${backchannel}/protocol/openid-connect/certs
            client:
                registration:
                    modux:
                        client-id: ${oidcClientId!service.name?lower_case?replace("[^a-z0-9]","-",'r')}
                        client-authentication-method: none
                        authorization-grant-type: authorization_code
                        scope: openid,profile,email
                        redirect-uri: ${r"${MODUX_PUBLIC_URL:http://localhost:"}${(service.port!8080)?c}}/login/oauth2/code/modux
                provider:
                    modux:
                        authorization-uri: ${idp.issuer}/protocol/openid-connect/auth
                        token-uri: ${backchannel}/protocol/openid-connect/token
                        jwk-set-uri: ${backchannel}/protocol/openid-connect/certs
                        user-info-uri: ${backchannel}/protocol/openid-connect/userinfo
                        user-name-attribute: preferred_username
</#if>

    datasource:
        url: jdbc:postgresql://127.0.0.1:5432/${service.name?lower_case?replace(" ","_")}
        username: user_app
        password: user_password
        driver-class-name: org.postgresql.Driver

    hikari:
        connection-timeout: 20000
        maximum-pool-size: 10

<#if useFlyway>
    # Schema is owned by Flyway migrations (src/main/resources/db/migration). Hibernate only
    # validates that the entities match the migrated schema — it never mutates it.
    # db/migration-pg holds Postgres-only artifacts (stored procedures); the local profile
    # does not load that location (H2 would not parse them — the JDBC fallback covers it).
    flyway:
        enabled: true
        baseline-on-migrate: true
        # migrations of your own are numbered from V1000: the next change of the model is a lower
        # number that a database already past them still has to run
        out-of-order: true
        locations: classpath:db/migration,classpath:db/migration-pg

</#if>
    jpa:
        database-platform: org.hibernate.dialect.PostgreSQLDialect
        hibernate:
            ddl-auto: ${useFlyway?then('validate', 'update')}
        show-sql: true
        properties:
            hibernate:
                format_sql: true

    cloud:
<#if consumers?has_content>
        function:
            definition: <#list consumers as c>${c.function}<#sep>;</#sep></#list>
</#if>
        stream:
<#if consumers?has_content>
            bindings:
<#list consumers as c>
                ${c.function}-in-0:
                    destination: ${c.topic}
                    group: ${c.group}
<#if busIdentity!false>
                    consumer:
                        # a message refused for its identity is not retried: it goes straight to the dead letters (if any)
                        retryable-exceptions:
                            java.lang.SecurityException: false
</#if>
</#list>
</#if>
            kafka:
<#if consumers?? && consumers?filter(c -> c.dlq?? || (service.kafkaEncryptionEnabled!false))?has_content>
                bindings:
<#list consumers?filter(c -> c.dlq?? || (service.kafkaEncryptionEnabled!false)) as c>
                    ${c.function}-in-0:
                        consumer:
<#if service.kafkaEncryptionEnabled!false>
                            converter-bean-name: protectedKafka
</#if>
<#if c.dlq??>
                            # what fails three times waits in this topic instead of being lost
                            enable-dlq: true
                            dlq-name: ${c.dlq}
                            dlq-producer-properties:
                                configuration:
                                    # keys are read as text: with the default (bytes) one that has a key could not be put aside
                                    key.serializer: org.apache.kafka.common.serialization.StringSerializer
<#if service.kafkaEncryptionEnabled!false>
                                    value.serializer: ${project.packageName}.infra.wire.ProtectedKafka$DeadLetter
                                    modux.wire.keyring: ${r"${modux.wire.keyring}"}
</#if>
<#if busIdentity!false>
                                    # a dead letter keeps the signature it came with: never signed here
                                    interceptor.classes: ""
</#if>
</#if>
</#list>
</#if>
                binder:
                    # One source of truth for the broker address: the docker profile overrides
                    # spring.kafka.bootstrap-servers via env and the binder follows it.
                    brokers: ${r"${spring.kafka.bootstrap-servers}"}
                    # topics are provisioned by the deployment; the generated compose and Kubernetes
                    # brokers let the binder create them (MODUX_KAFKA_AUTO_CREATE_TOPICS=true)
                    auto-create-topics: ${r"${MODUX_KAFKA_AUTO_CREATE_TOPICS:false}"}
<#if service.kafkaEncryptionEnabled!false>
                    configuration:
                        security.protocol: ${r"${spring.kafka.security.protocol}"}
</#if>
                    consumer-properties:
                        # as they come: an event may be Avro, and what fails is put aside exactly as it was
                        value.deserializer: org.apache.kafka.common.serialization.ByteArrayDeserializer
<#if (busIdentity!false) || (service.kafkaEncryptionEnabled!false)>
                    producer-properties:
<#if service.kafkaEncryptionEnabled!false>
                        value.serializer: ${project.packageName}.infra.wire.ProtectedKafka$Writer
                        modux.wire.keyring: ${r"${modux.wire.keyring}"}
</#if>
</#if>
<#if busIdentity!false>
                        # every message is signed with who it is on behalf of (BusIdentityInterceptor)
                        interceptor.classes: ${project.packageName}.infra.in.security.BusIdentityInterceptor
                        modux.bus.secret: ${r"${modux.bus.secret}"}
</#if>

    kafka:
        # Host-run default: kafka's host listener, which docker-compose.host-ports.yml publishes on 29092.
        bootstrap-servers: localhost:29092
        # A broker with TLS and SASL: KAFKA_SECURITY_PROTOCOL=SASL_SSL, KAFKA_SASL_MECHANISM
        # (SCRAM-SHA-512, PLAIN…) and KAFKA_SASL_JAAS_CONFIG, from the deployment's secrets
        security:
            protocol: <#if service.kafkaEncryptionEnabled!false>${r"${KAFKA_SECURITY_PROTOCOL:SSL}"}<#else>${r"${KAFKA_SECURITY_PROTOCOL:PLAINTEXT}"}</#if>
        properties:
            sasl.mechanism: ${r"${KAFKA_SASL_MECHANISM:PLAIN}"}
            sasl.jaas.config: ${r"${KAFKA_SASL_JAAS_CONFIG:}"}
        consumer:
            group-id: ${service.name?lower_case?replace(" ","-")}-group
            auto-offset-reset: earliest
            key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
            value-deserializer: org.apache.kafka.common.serialization.StringDeserializer
        producer:
            key-serializer: org.apache.kafka.common.serialization.StringSerializer
            value-serializer: org.apache.kafka.common.serialization.ByteArraySerializer

<#if (contentStores![])?has_content>
# Where the contents (files, images, videos) are kept: any S3-compatible store. These defaults are
# the local one up.sh starts; every environment sets its own (<STORE>_ENDPOINT, _BUCKET, _ACCESS_KEY…).
# With a public endpoint, browsers fetch the files straight from the store; without it, through here.
modux:
    content:
<#list contentStores as c>
        ${c.name}:
            endpoint: ${r"${"}${c.env}_ENDPOINT:http://localhost:8333${r"}"}
            public-endpoint: ${r"${"}${c.env}_PUBLIC_ENDPOINT:${r"}"}
            bucket: ${r"${"}${c.env}_BUCKET:${c.bucket}${r"}"}
            region: ${r"${"}${c.env}_REGION:us-east-1${r"}"}
            access-key: ${r"${"}${c.env}_ACCESS_KEY:modux${r"}"}
            secret-key: ${r"${"}${c.env}_SECRET_KEY:modux-local${r"}"}
            create-bucket: ${r"${"}${c.env}_CREATE_BUCKET:true${r"}"}
</#list>

</#if>
logging:
    level:
        org.hibernate.SQL: DEBUG
        org.springframework.kafka: INFO
<#if busIdentity!false>

# the key that signs the messages this service puts on the bus (the system's: MODUX_AUTH_SECRET)
modux:
    bus:
        secret: ${r"${MODUX_AUTH_SECRET:}"}
</#if>

---
# Local profile: H2 in-memory database. Kafka/stream stays auto-configured (so beans like
# StreamBridge are available), but with no broker reachable the consumers must not start and
# the broker-metadata calls must fail fast — otherwise startup blocks on endless admin retries
# before ever reaching «Started».
spring:
    config:
        activate:
            on-profile: local
    datasource:
        url: jdbc:h2:mem:${service.name?lower_case?replace(" ","_")?replace("-","_")};DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE<#if useFlyway>;MODE=PostgreSQL</#if>
        username: sa
        password:
        driver-class-name: org.h2.Driver
<#if useFlyway>
    # Run the same Flyway migrations against the in-memory H2 (PostgreSQL compatibility mode), so a
    # local boot exercises the real schema. Hibernate does not touch DDL here.
    flyway:
        enabled: true
        locations: classpath:db/migration
</#if>
    jpa:
        database-platform: org.hibernate.dialect.H2Dialect
        hibernate:
            ddl-auto: ${useFlyway?then('validate', 'create-drop')}
        open-in-view: false
    h2:
        console:
            enabled: true
    cloud:
        function:
            # No broker in local: no consumer functions are created, so no binding ever blocks
            # startup on broker-metadata retries. StreamBridge still produces on demand.
            definition: ""
        stream:
            kafka:
                binder:
                    auto-create-topics: false
                    configuration:
                        # Fail fast when no broker is reachable: the default retries (effectively
                        # infinite) froze startup for minutes on the admin metadata calls.
                        default.api.timeout.ms: 5000
                        request.timeout.ms: 3000
                        retries: 1
                        retry.backoff.ms: 500
<#if busIdentity!false>
modux:
    bus:
        # a developer's machine: the development key when MODUX_AUTH_SECRET is not set
        secret: ${r"${MODUX_AUTH_SECRET:modux-dev-secret-change-me}"}
</#if>
