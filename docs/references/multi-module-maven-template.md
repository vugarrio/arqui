---
description: Estructura y POM padre corporativo para proyectos multi-módulo tipo Arquitectura Hexagonal.
---

# Plantilla Maven Multi-Módulo (ARCH-21)

Esta skill proporciona la estructura de dependencias de un POM padre (`pom.xml` en la raíz) que bloquea versiones y obliga al uso de la estructura canónica.

## `pom.xml` (Parent)

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <!-- Información del servicio -->
    <groupId>com.empresa</groupId>
    <artifactId>mi-servicio</artifactId>
    <version>1.0.0-SNAPSHOT</version>
    <packaging>pom</packaging>
    <name>mi-servicio</name>
    <description>Microservicio corporativo Multi-Módulo</description>

    <modules>
        <module>mi-servicio-domain</module>
        <module>mi-servicio-application</module>
        <module>mi-servicio-infrastructure</module>
        <module>mi-servicio-bootstrap</module>
    </modules>

    <properties>
        <java.version>21</java.version>
        <maven.compiler.source>21</maven.compiler.source>
        <maven.compiler.target>21</maven.compiler.target>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
        
        <!-- Versión centralizada de Spring Boot -->
        <spring-boot.version>3.2.4</spring-boot.version> <!-- Ajustar según lo vigente -->
        
        <!-- Otras tecnologías base -->
        <mapstruct.version>1.5.5.Final</mapstruct.version>
        <openapi-generator.version>7.3.0</openapi-generator.version>
    </properties>

    <!-- Importar BOM (Bill Of Materials) de Spring -->
    <dependencyManagement>
        <dependencies>
            <dependency>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-dependencies</artifactId>
                <version>${spring-boot.version}</version>
                <type>pom</type>
                <scope>import</scope>
            </dependency>
        </dependencies>
    </dependencyManagement>

    <!-- Dependencias comunes a TODOS los módulos (Tests, Lombok, etc) -->
    <dependencies>
        <dependency>
            <groupId>org.projectlombok</groupId>
            <artifactId>lombok</artifactId>
            <optional>true</optional>
        </dependency>
        <dependency>
            <groupId>org.junit.jupiter</groupId>
            <artifactId>junit-jupiter</artifactId>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>org.assertj</groupId>
            <artifactId>assertj-core</artifactId>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>org.mockito</groupId>
            <artifactId>mockito-junit-jupiter</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>

    <build>
        <pluginManagement>
            <plugins>
                <!-- Plugin del compilador -->
                <plugin>
                    <groupId>org.apache.maven.plugins</groupId>
                    <artifactId>maven-compiler-plugin</artifactId>
                    <version>3.11.0</version>
                    <configuration>
                        <source>${java.version}</source>
                        <target>${java.version}</target>
                        <parameters>true</parameters> <!-- Útil para Spring 3.2+ -->
                        <annotationProcessorPaths>
                            <path>
                                <groupId>org.projectlombok</groupId>
                                <artifactId>lombok</artifactId>
                                <version>1.18.30</version> <!-- Usar versión compatible con su JDK -->
                            </path>
                            <!-- Si se usase MapStruct, iría aquí -->
                        </annotationProcessorPaths>
                    </configuration>
                </plugin>
            </plugins>
        </pluginManagement>
    </build>
</project>
```

## Reglas de Dependencias Inter-Modulares
El archivo pom de cada submódulo debe tener las dependencias mínimas marcadas.

1.  **`domain/pom.xml`**: Cero dependencias adicionales (sólo Lombok o utilidades puras de Java que ya heredará del parent).
2.  **`application/pom.xml`**: Su única dependencia de proyecto debe ser `<artifactId>mi-servicio-domain</artifactId>`.
3.  **`infrastructure/pom.xml`**: Depende de `<artifactId>mi-servicio-domain</artifactId>` y `<artifactId>mi-servicio-application</artifactId>`, y aquí se inyectan las librerías técnicas completas (`spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `spring-kafka`, `openapi-generator`, etc).
4.  **`boot/pom.xml`**: Depende de `<artifactId>mi-servicio-infrastructure</artifactId>`. Única dependencia adicional es `spring-boot-starter-actuator` y el plugin `<artifactId>spring-boot-maven-plugin</artifactId>` para empaquetar el JAR.
