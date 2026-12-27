<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>${xmlText(project.packageName)}</groupId>
        <artifactId>${xmlText(service.name?replace(" ","-")?lower_case)}-parent</artifactId>
        <version>${xmlText(project.version!'0.0.1-SNAPSHOT')}</version>
    </parent>
    <artifactId>${xmlText(service.name?replace(" ","-")?lower_case)}-app</artifactId>
    <name>${xmlText(service.name)} App</name>
    <properties>
        <java.version>21</java.version>
    </properties>
    <dependencies>
<#list service.modules as module>
        <dependency>
            <groupId>${xmlText(project.packageName)}</groupId>
            <artifactId>${xmlText(module.name?lower_case?replace("[^a-z0-9]","",'r'))}</artifactId>
            <version>${xmlText(project.version!'0.0.1-SNAPSHOT')}</version>
        </dependency>
</#list>
        <!-- developer-owned implementations of generated hooks (never overwritten) -->
        <dependency>
            <groupId>${xmlText(project.packageName)}</groupId>
            <artifactId>${xmlText(service.name?replace(" ","-")?lower_case)}-custom</artifactId>
            <version>${xmlText(project.version!'0.0.1-SNAPSHOT')}</version>
        </dependency>
        <dependency>
            <groupId>io.mateu</groupId>
            <artifactId>mateu-annotation-processor-mvc</artifactId>
            <version>${xmlText(mateuVersion)}</version>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-webmvc</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-security</artifactId>
        </dependency>
        <!-- API-only: the generated pages annotate required fields; Mateu renders the
             indicator from them. No provider needed. -->
        <dependency>
            <groupId>jakarta.validation</groupId>
            <artifactId>jakarta.validation-api</artifactId>
        </dependency>
<#if localPermissions>
        <!-- what the caller may do: @RequiresPermission and the scopes of its permissions -->
        <dependency>
            <groupId>io.mateu.modux</groupId>
            <artifactId>modux-permissions</artifactId>
            <version>${moduxPermissionsVersion}</version>
        </dependency>
</#if>
<#if idp??>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-oauth2-client</artifactId>
        </dependency>
        <!-- The apiFilterChain validates the shell's keycloak JWTs on the machine paths -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-oauth2-resource-server</artifactId>
        </dependency>
</#if>
        <dependency>
            <groupId>org.springframework.cloud</groupId>
            <artifactId>spring-cloud-starter-stream-kafka</artifactId>
        </dependency>
        <dependency>
            <groupId>org.postgresql</groupId>
            <artifactId>postgresql</artifactId>
            <scope>runtime</scope>
        </dependency>
        <dependency>
            <groupId>com.h2database</groupId>
            <artifactId>h2</artifactId>
            <scope>runtime</scope>
        </dependency>
        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <optional>true</optional>
        </dependency>
<#if (project.dbMigrationTool!'Flyway') != 'None'>
        <!-- Database schema evolution: Flyway owns the schema; Hibernate only validates it -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-flyway</artifactId>
        </dependency>
        <dependency>
            <groupId>org.flywaydb</groupId>
            <artifactId>flyway-core</artifactId>
        </dependency>
        <dependency>
            <groupId>org.flywaydb</groupId>
            <artifactId>flyway-database-postgresql</artifactId>
        </dependency>
</#if>
<#if (pacts!false) || (service.outboxEnabled!false) || (service.kafkaEncryptionEnabled!false)>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
</#if>
<#if pacts!false>
        <!-- the pacts of those who call this service, verified against it (PactProviderTest) -->
        <dependency>
            <groupId>au.com.dius.pact.provider</groupId>
            <artifactId>junit5</artifactId>
            <version>4.7.7</version>
            <scope>test</scope>
        </dependency>
</#if>
    </dependencies>
    <build>
        <plugins>
            <!-- what the tests of every module went through, the custom ones too: target/site/jacoco-aggregate -->
            <plugin>
                <groupId>org.jacoco</groupId>
                <artifactId>jacoco-maven-plugin</artifactId>
                <executions>
                    <execution>
                        <id>report-aggregate</id>
                        <phase>test</phase>
                        <goals>
                            <goal>report-aggregate</goal>
                        </goals>
                    </execution>
                </executions>
            </plugin>
            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-compiler-plugin</artifactId>
                <configuration>
                    <annotationProcessorPaths>
                        <path>
                            <groupId>org.projectlombok</groupId>
                            <artifactId>lombok</artifactId>
                        </path>
                        <path>
                            <groupId>io.mateu</groupId>
                            <artifactId>mateu-annotation-processor-mvc</artifactId>
                            <version>${xmlText(mateuVersion)}</version>
                        </path>
                    </annotationProcessorPaths>
                </configuration>
            </plugin>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
                <configuration>
                    <excludes>
                        <exclude>
                            <groupId>org.projectlombok</groupId>
                            <artifactId>lombok</artifactId>
                        </exclude>
                    </excludes>
                </configuration>
            </plugin>
        </plugins>
    </build>
</project>
