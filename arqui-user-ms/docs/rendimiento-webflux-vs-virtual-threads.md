# Eficiencia y Concurrencia: Virtual Threads + AOT vs WebFlux

Este documento explica cómo la arquitectura actual del microservicio `arqui-user-ms` logra igualar (y en muchos casos superar) el rendimiento, footprint de memoria y nivel de concurrencia de una aplicación reactiva construida con Spring WebFlux (`Mono`/`Flux`), pero manteniendo la simplicidad y lectura lineal del código imperativo clásico.

---

## 1. Virtual Threads (El reemplazo a WebFlux)

Durante años, la forma de lograr alta concurrencia en Java (miles de request por segundo sin consumir toda la memoria RAM) era usar la programación reactiva (Spring WebFlux / Project Reactor). WebFlux usa un modelo de *Event-Loop* con un número muy pequeño de hilos que nunca se bloquean. 

El problema de WebFlux es su extrema complejidad de desarrollo, debug y mantenibilidad: obliga a usar tipos monádicos (`Mono<User>`, `Flux<User>`), el stacktrace se rompe y las llamadas a base de datos deben usar drivers reactivos limitados (R2DBC).

**La Solución en Java 21: Virtual Threads (Project Loom)**

En lugar de delegar la concurrencia a nivel de Framework (Reactor), Java 21 lo soluciona a nivel de la Máquina Virtual de Java (JVM). 

### ¿Dónde está configurado en el proyecto?

Se ha configurado en el archivo `application.yml` del módulo ejecutable central (`arqui-user-ms-bootstrap/src/main/resources/application.yml`):

```yaml
spring:
  threads:
    virtual:
      enabled: true
```

### ¿Cómo funciona bajo el capó?

Al poner `spring.threads.virtual.enabled=true`, el servidor web embebido (Tomcat) deja de encolar peticiones en un Thread Pool tradicional pesado. 

En su lugar, Tomcat asigna un **Virtual Thread** a cada request HTTP entrante.
1. Un Virtual Thread es extremadamente barato (ocupa unos pocos kilobytes de memoria RAM en lugar de varios Megabytes como un Thread normal del sistema operativo). Podemos tener millones de Virtual Threads activos simultáneamente.
2. Cuando el código de nuestro Caso de Uso o Adaptador de Persistencia hace una operación bloqueante (por ejemplo, buscar el `User` en la base de datos PostgreSQL mediante Hibernate/JDBC), la JVM se da cuenta.
3. La JVM **pausa (unmount)** el Virtual Thread, guardando su estado en el Heap, y libera el hilo físico del procesador (Carrier Thread).
4. El hilo físico instantáneamente empieza a atender la petición HTTP de **otro usuario**.
5. Cuando la base de datos devuelve el resultado, el Virtual Thread se **despierta (mount)** en cualquier hilo físico libre y continúa la ejecución de manera secuencial normal.

**Resultado:** Código 100% bloqueante, síncrono, tradicional y usando librerías de toda la vida (Hibernate, JDBC puro), pero rindiendo exactamente igual que un servidor asíncrono-reactivo.

---

## 2. AOT (Ahead-Of-Time) y Compilación GraalVM Native Image

El segundo pilar para igualar la eficiencia de recursos es el tiempo de arranque y el tamaño de la memoria de la aplicación en reposo. 

Normalmente, las aplicaciones Java se compilan a *Bytecode* y luego la JVM usa un compilador *JIT (Just-In-Time)* que perfila e interpreta el código en tiempo de ejecución. Esto causa un arranque lento (varios segundos) y un alto consumo inicial de RAM, problemas comunes frente a lenguajes nativos (Go, Rust).

**AOT (Ahead-of-Time)** es una técnica introducida por Spring Boot 3 + GraalVM.

Antes de arrancar la aplicación, el plugin AOT de Maven analiza absolutamente todo tu código fuente, las dependencias de Spring, todas las anotaciones (`@RestController`, `@Entity`) y resuelve todo el Reflection y creación de Proxys en **tiempo de compilación**.

Luego, le pasa ese código súper optimizado al compilador de **GraalVM**, que emite un binario nativo (un archivo ejecutable `.exe` en Windows o `ELF` en Linux) que contiene tu aplicación + un Garbage Collector mínimo, **sin necesitar la JVM completa (Sin JRE/JDK)**.

### Beneficios del Binario Nativo AOT:
- Arranque de la aplicación Spring Boot completo en menos de **50 milisegundos**.
- Consumo de memoria RAM inicial en Docker que puede bajar de los **500MB habituales a menos de 50MB**.
- El contenedor final de Docker es minúsculo (scratch y el binario).

### ¿Cómo habilitarlo en nuestro `pom.xml`?

Como usamos un proyecto Custom Multi-Modulo, si deseas experimentar con imágenes nativas, debemos agregar en `<build><plugins>` del archivo `arqui-user-ms-bootstrap/pom.xml` lo siguiente:

```xml
<build>
    <plugins>
        <!-- Plugin estándar de empaquetado y AOT -->
        <plugin>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-maven-plugin</artifactId>
            <executions>
                <execution>
                    <id>process-aot</id>
                    <goals>
                        <goal>process-aot</goal>
                    </goals>
                </execution>
            </executions>
        </plugin>
        
        <!-- Plugin de GraalVM para generar el binario nativo -->
        <!-- Requiere que el entorno tenga GraalVM 21 JDK + Native Image instalados -->
        <plugin>
            <groupId>org.graalvm.buildtools</groupId>
            <artifactId>native-maven-plugin</artifactId>
            <executions>
                <execution>
                    <id>build-native</id>
                    <goals>
                        <goal>compile-no-fork</goal>
                    </goals>
                    <phase>package</phase>
                </execution>
            </executions>
        </plugin>
    </plugins>
</build>
```

Y luego, generar el ejecutable nativo usando el perfil de maven oficial que provee Spring Boot `native`:
```bash
mvn -Pnative native:compile
```

O, para que Spring construya directamente una imagen Docker nativa sin necesidad de instalar GraalVM en tu máquina local:
```bash
mvn spring-boot:build-image -Pnative
```

Con estas dos tecnologías (Virtual Threads para alta concurrencia en I/O bloqueante) y GraalVM Native Image (para tiempo de arranque instantáneo y memoria compacta), el Microservicio alcanza especificaciones Cloud-Native "Serverless" y "Scale-to-Zero" del más alto estándar de la industria.
