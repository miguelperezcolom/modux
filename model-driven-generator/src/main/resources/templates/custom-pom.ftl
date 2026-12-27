<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>
    <parent>
        <groupId>${xmlText(project.packageName)}</groupId>
        <artifactId>${xmlText(service.name?replace(" ","-")?lower_case)}-parent</artifactId>
        <version>${xmlText(project.version!'0.0.1-SNAPSHOT')}</version>
    </parent>
    <artifactId>${xmlText(service.name?replace(" ","-")?lower_case)}-custom</artifactId>
    <name>${xmlText(service.name)} Custom</name>
    <description>Developer-owned implementations of generated hooks. Everything in it is yours but this pom.xml, which is generated: add dependencies in dependencies.xml, next to it.</description>
    <dependencies>
<#list service.modules as module>
        <dependency>
            <groupId>${xmlText(project.packageName)}</groupId>
            <artifactId>${xmlText(module.name?lower_case?replace("[^a-z0-9]","",'r'))}</artifactId>
            <version>${xmlText(project.version!'0.0.1-SNAPSHOT')}</version>
        </dependency>
</#list>
        <dependency>
            <groupId>org.springframework</groupId>
            <artifactId>spring-context</artifactId>
        </dependency>
        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <optional>true</optional>
        </dependency>
<#if ownDependencies?has_content>
        <!-- yours: dependencies.xml, next to this file -->
        ${ownDependencies}
</#if>
        <!-- the tests of the scenarios, yours too -->
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>
    <build>
        <plugins>
            <plugin>
                <!-- On Java 23+ annotation processing is no longer implicit: without this
                     declaration Lombok silently does nothing and the module fails to compile. -->
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-compiler-plugin</artifactId>
                <configuration>
                    <annotationProcessorPaths>
                        <path>
                            <groupId>org.projectlombok</groupId>
                            <artifactId>lombok</artifactId>
                        </path>
                    </annotationProcessorPaths>
                </configuration>
            </plugin>
        </plugins>
    </build>
</project>
