<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>${xmlText(project.packageName)}</groupId>
        <artifactId>${xmlText(service.name?replace(" ","-")?lower_case)}-parent</artifactId>
        <version>${xmlText(project.version!'0.0.1-SNAPSHOT')}</version>
    </parent>
    <artifactId>${xmlText(module.name?lower_case?replace("[^a-z0-9]","",'r'))}</artifactId>
    <name>${xmlText(module.name)}</name>
    <properties>
        <java.version>21</java.version>
        <playwright.version>1.49.0</playwright.version>
        <e2e.excluded>e2e</e2e.excluded>
    </properties>
    <dependencies>
<#if mail!false>
        <!-- the email port's SMTP adapter (the deployment declares an email provider) -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-mail</artifactId>
        </dependency>
</#if>
<#if contents??>
        <!-- the content store's S3 adapter (files, images, videos) -->
        <dependency>
            <groupId>software.amazon.awssdk</groupId>
            <artifactId>s3</artifactId>
            <version>2.29.52</version>
            <exclusions>
                <exclusion>
                    <groupId>software.amazon.awssdk</groupId>
                    <artifactId>netty-nio-client</artifactId>
                </exclusion>
                <exclusion>
                    <groupId>software.amazon.awssdk</groupId>
                    <artifactId>apache-client</artifactId>
                </exclusion>
            </exclusions>
        </dependency>
        <dependency>
            <groupId>software.amazon.awssdk</groupId>
            <artifactId>url-connection-client</artifactId>
            <version>2.29.52</version>
        </dependency>
</#if>
<#if localPermissions>
        <!-- what the caller may do: @RequiresPermission and the scopes of its permissions -->
        <dependency>
            <groupId>io.mateu.modux</groupId>
            <artifactId>modux-permissions</artifactId>
            <version>${moduxPermissionsVersion}</version>
        </dependency>
</#if>
        <!-- use cases restricted to a role carry @PreAuthorize -->
        <dependency>
            <groupId>org.springframework.security</groupId>
            <artifactId>spring-security-core</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-data-jpa</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-webmvc</artifactId>
        </dependency>
        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <optional>true</optional>
        </dependency>
        <dependency>
            <groupId>io.mateu</groupId>
            <artifactId>mateu-annotation-processor-mvc</artifactId>
            <version>${xmlText(mateuVersion)}</version>
        </dependency>
        <dependency>
            <groupId>io.mateu</groupId>
            <artifactId>mateu-mvc</artifactId>
            <version>${xmlText(mateuVersion)}</version>
        </dependency>
        <dependency>
            <groupId>io.mateu</groupId>
            <artifactId>${xmlText(renderer!defaultRenderer)}</artifactId>
            <version>${xmlText(mateuVersion)}</version>
        </dependency>
        <dependency>
            <groupId>io.mateu.workflow</groupId>
            <artifactId>shared</artifactId>
            <version>${xmlText(eventConductorVersion)}</version>
        </dependency>
        <!-- the model's validations on the use-case commands: @Valid at the REST border, @Validated use cases -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-validation</artifactId>
        </dependency>
        <!-- Messaging (event subscriptions: org.springframework.messaging.Message + functional bindings) -->
        <dependency>
            <groupId>org.springframework.cloud</groupId>
            <artifactId>spring-cloud-stream</artifactId>
        </dependency>
<#if waits!false>
        <!-- how far what arrives has been read, before giving up what is missing for lost (Arrivals) -->
        <dependency>
            <groupId>org.springframework.kafka</groupId>
            <artifactId>spring-kafka</artifactId>
        </dependency>
</#if>
<#if grpc!false>
        <!-- gRPC border of the exposedAsGrpc use cases (src/main/proto → stubs at build time) -->
        <dependency>
            <groupId>org.springframework.grpc</groupId>
            <artifactId>spring-grpc-spring-boot-starter</artifactId>
            <version>1.0.3</version>
        </dependency>
        <dependency>
            <groupId>io.grpc</groupId>
            <artifactId>grpc-services</artifactId>
            <version>1.77.1</version>
        </dependency>
        <dependency>
            <groupId>com.google.protobuf</groupId>
            <artifactId>protobuf-java-util</artifactId>
            <version>4.33.4</version>
        </dependency>
</#if>
<#if soap!false>
        <!-- SOAP border of the exposedAsSoap use cases (Spring-WS; WSDL from src/main/resources/soap) -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-webservices</artifactId>
        </dependency>
        <dependency>
            <groupId>wsdl4j</groupId>
            <artifactId>wsdl4j</artifactId>
            <version>1.6.3</version>
        </dependency>
</#if>
<#if avro!false>
        <!-- Events as Avro (EventPayloads: Confluent wire format, schemas in the Apicurio registry) -->
        <dependency>
            <groupId>org.apache.avro</groupId>
            <artifactId>avro</artifactId>
            <version>1.12.0</version>
        </dependency>
</#if>
<#list siblingModules![] as sibling>
        <!-- a designed page of this module wires a use case / query of ${xmlText(sibling)} -->
        <dependency>
            <groupId>${xmlText(project.packageName)}</groupId>
            <artifactId>${xmlText(sibling)}</artifactId>
            <version>${xmlText(project.version!'0.0.1-SNAPSHOT')}</version>
        </dependency>
</#list>
<#if gatewayContracts!false>
        <!-- the gateways' consumer contract tests run their adapters against the generated doubles -->
        <dependency>
            <groupId>org.wiremock</groupId>
            <artifactId>wiremock-standalone</artifactId>
            <version>3.13.1</version>
            <scope>test</scope>
        </dependency>
</#if>
<#if batonCommands!false>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-oauth2-resource-server</artifactId>
        </dependency>
        <dependency>
            <groupId>com.h2database</groupId>
            <artifactId>h2</artifactId>
            <scope>test</scope>
        </dependency>
</#if>
        <!-- Test -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>com.microsoft.playwright</groupId>
            <artifactId>playwright</artifactId>
            <version>${r"${playwright.version}"}</version>
            <scope>test</scope>
        </dependency>
    </dependencies>
    <build>
        <plugins>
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
<#if grpc!false>
            <!-- the gRPC stubs from src/main/proto (protoc and its grpc-java plugin are fetched by the plugin) -->
            <plugin>
                <groupId>io.github.ascopes</groupId>
                <artifactId>protobuf-maven-plugin</artifactId>
                <version>5.1.13</version>
                <configuration>
                    <protoc>4.33.4</protoc>
                    <plugins>
                        <plugin kind="binary-maven">
                            <groupId>io.grpc</groupId>
                            <artifactId>protoc-gen-grpc-java</artifactId>
                            <version>1.77.1</version>
                        </plugin>
                    </plugins>
                </configuration>
                <executions>
                    <execution>
                        <goals>
                            <goal>generate</goal>
                        </goals>
                    </execution>
                </executions>
            </plugin>
</#if>
            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-surefire-plugin</artifactId>
                <configuration>
                    <excludedGroups>${r"${e2e.excluded}"}</excludedGroups>
                </configuration>
            </plugin>
        </plugins>
    </build>
    <profiles>
        <!-- `mvn test -Dgroups=e2e` runs the browser tests the default build leaves out -->
        <profile>
            <id>e2e</id>
            <activation>
                <property>
                    <name>groups</name>
                    <value>e2e</value>
                </property>
            </activation>
            <properties>
                <e2e.excluded></e2e.excluded>
            </properties>
        </profile>
    </profiles>
</project>
