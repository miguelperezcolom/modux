server:
  port: ${r"${CATALOG_PORT:"}${port?c}${r"}"}

spring:
  application:
    name: ${catalogArtifactId}
