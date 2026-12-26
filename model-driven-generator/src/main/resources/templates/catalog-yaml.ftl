server:
  port: ${r"${CATALOG_PORT:"}${port?c}${r"}"}
  # behind the gateway: a redirect (to the login) must not name this container's host
  tomcat:
    use-relative-redirects: true

spring:
  application:
    name: ${catalogArtifactId}
