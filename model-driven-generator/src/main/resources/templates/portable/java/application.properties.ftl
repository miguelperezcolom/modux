<#if profile == "java-quarkus">
quarkus.http.host=127.0.0.1
quarkus.http.port=${r"${PORT:"}${port}}
<#else>
micronaut.application.name=${slug}
micronaut.server.host=127.0.0.1
micronaut.server.port=${r"${PORT:"}${port}}
</#if>
