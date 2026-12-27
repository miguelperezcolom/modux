# Publishes the infrastructure of docker-compose.yml on this machine, for what runs outside Docker:
# a service started from the IDE, a SQL client<#if usesBroker!true>, a Kafka tool</#if>. These ports must be free; they answer on
# this machine only (127.0.0.1).
#   docker compose -f docker-compose.yml -f docker-compose.host-ports.yml up -d
services:
  postgres:
    ports:
      - "127.0.0.1:5432:5432"
<#if usesBroker!true>
  kafka:
    ports:
      - "127.0.0.1:29092:29092"
</#if>
<#if mail!false>
  mailpit:
    ports:
      - "127.0.0.1:1025:1025"
</#if>
