# JettraRest - Comprehensive Guide & Architecture Manual

## 1. Overview & Architecture
`JettraRest` is an asynchronous, annotation-driven REST and HTTP micro-framework built on Java 25 Virtual Threads. It simplifies the definition, routing, serialization, and validation of RESTful web APIs across Jettra services.

---

## 2. Key Features
- **Declarative HTTP Annotations**: `@Path`, `@GET`, `@POST`, `@PUT`, `@DELETE`, `@PathParam`, `@QueryParam`, `@Body`.
- **Integrated JSON Content Negotiation**: Direct binding with `JettraJSON` for request/response payloads.
- **Virtual Thread Dispatching**: Every incoming HTTP request executes on an ultra-lightweight virtual thread.
- **Filter and Interceptor Pipelines**: Built-in hooks for authentication, CORS, rate limiting, and structured logging.

---

## 3. Installation
```xml
<dependency>
    <groupId>io.jettra</groupId>
    <artifactId>JettraRest</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

---

## 4. Usage & Code Examples

### 4.1 Defining a REST Resource
```java
package com.example.api;

import io.jettra.rest.annotation.*;
import io.jettra.rest.response.RestResponse;

@Path("/api/v1/customers")
public class CustomerResource {

    public record CustomerDto(String id, String name, String email) {}

    @GET
    @Path("/{id}")
    public RestResponse getCustomer(@PathParam("id") String id) {
        CustomerDto customer = new CustomerDto(id, "Carlos Mendez", "carlos@example.com");
        return RestResponse.ok(customer);
    }

    @POST
    public RestResponse createCustomer(@Body CustomerDto body) {
        System.out.println("Created customer: " + body.name());
        return RestResponse.created(body);
    }
}
```

### 4.2 Generating REST Resources at Compile Time with `@RestRepository` (`RF-22`)

Instead of writing boilerplate REST controllers manually, annotate a `@Repository` interface with `@RestRepository`. During `javac` compilation, `RestRepositoryProcessor` automatically generates the corresponding `<Name>Rest` resource class (e.g., `ProductRepository` -> `ProductRest`), mapping every method to HTTP verbs, path/query/body parameters, and JettraJWT declarative security.

#### Repository Interface
```java
package com.example.repository;

import io.jettra.rest.annotations.DenyAll;
import io.jettra.rest.annotations.PermitAll;
import io.jettra.rest.annotations.Repository;
import io.jettra.rest.annotations.RestRepository;
import io.jettra.rest.annotations.accreditation.RolesAllowed;
import java.util.List;

@Repository
@RestRepository(
    path = "/api/v1/products",
    secured = true,
    rolesAllowed = {"ADMIN", "USER"},
    declareRoles = {"ADMIN", "USER"}
)
public interface ProductRepository {

    // -> @GET @Path("/{id}") with @PathParam("id")
    Persona findById(String id);

    // -> @GET with @PermitAll (public endpoint)
    @PermitAll
    List<Persona> findAll();

    // -> @POST with JSON body and @RolesAllowed({"ADMIN"})
    @RolesAllowed({"ADMIN"})
    Persona save(Persona persona);

    // -> @PUT @Path("/{id}") with @PathParam("id") + JSON body
    @RolesAllowed({"ADMIN"})
    Persona update(String id, Persona persona);

    // -> @DELETE @Path("/{id}") with @PathParam("id")
    @RolesAllowed({"ADMIN"})
    boolean deleteById(String id);

    // -> @GET @Path("/search-by-name") with @QueryParam("name")
    List<Persona> searchByName(String name);

    // -> @DenyAll (HTTP 403)
    @DenyAll
    void purgeInternal();
}
```

#### Generated Resource (`ProductRest.java` at compile time)
```java
@Path("/api/v1/products")
@Produces("application/json")
@Consumes("application/json")
@Secured
@DeclareRoles({"ADMIN", "USER"})
@RolesAllowed({"ADMIN", "USER"})
public class ProductRest {

    @Inject
    private ProductRepository repository;

    public ProductRest() {}

    public ProductRest(ProductRepository repository) {
        this.repository = repository;
    }

    @GET
    @Path("/{id}")
    public Persona findById(@PathParam("id") String id) {
        return this.repository.findById(id);
    }
    // ...remaining endpoints generated automatically
}
```

#### Maven Compiler Configuration (Java 25+)
Ensure `-parameters` is enabled so parameter names (`id`, `name`, etc.) are preserved for `@PathParam` and `@QueryParam` generation:
```xml
<plugin>
    <groupId>org.apache.maven.plugins</groupId>
    <artifactId>maven-compiler-plugin</artifactId>
    <version>3.13.0</version>
    <configuration>
        <release>25</release>
        <parameters>true</parameters>
        <annotationProcessorPaths>
            <path>
                <groupId>io.jettra</groupId>
                <artifactId>JettraRest</artifactId>
                <version>1.0.0-SNAPSHOT</version>
            </path>
        </annotationProcessorPaths>
    </configuration>
</plugin>
```

---

## 5. Guía Completa: Creación del Proyecto `JettraStoreExampleMicroservices`

Este capítulo explica paso a paso cómo crear, configurar, implementar, asegurar y probar un proyecto completo de microservicios en **Java 25+** basado en `JettraServer`, `JettraRest`, `JettraStoreDriver` (conectado a un clúster **JettraStore**), **Eclipse MicroProfile Rest Client**, seguridad **JWT / JettraSecurityDB** y documentación interactiva **Swagger-UI (JettraFlux)**.

### 5.1 Arquitectura y Estructura del Proyecto

El proyecto `JettraStoreExampleMicroservices` implementa un dominio de facturación y directorio de personas sobre la base de datos `example_factura_db`, combinando los tres patrones principales de exposición REST soportados por Jettra:

1. **Generación en tiempo de compilación con `@RestRepository`** (`PersonaRepository` -> genera `PersonaRestRepository` en `target/generated-sources/annotations`).
2. **Recursos REST de negocio y telemetría** (`FacturaResource` y `SystemInfoResource` con anotaciones OpenAPI).
3. **Clientes y recursos Eclipse MicroProfile Rest Client** (`ClienteRestClient`/`ClienteRest` y `FacturaRestClient`/`FacturaRest`).

```text
JettraStoreExampleMicroservices/
├── pom.xml
└── src/
    ├── main/
    │   ├── java/io/jettra/example/microservices/
    │   │   ├── App.java
    │   │   ├── config/
    │   │   │   └── ClusterConfigLoader.java
    │   │   ├── model/
    │   │   │   ├── Persona.java
    │   │   │   ├── Cliente.java
    │   │   │   ├── DetalleFactura.java
    │   │   │   └── Factura.java
    │   │   ├── restrepository/
    │   │   │   ├── PersonaRepository.java        (@Repository + @RestRepository)
    │   │   │   └── JettraPersonaRepository.java  (Persistencia JettraStore)
    │   │   ├── repository/
    │   │   │   ├── ClienteRepository.java
    │   │   │   ├── JettraClienteRepository.java
    │   │   │   ├── ClienteRestClient.java        (@RegisterRestClient)
    │   │   │   ├── ClienteRest.java              (Implementación MP Rest Client)
    │   │   │   ├── FacturaRepository.java
    │   │   │   ├── JettraFacturaRepository.java
    │   │   │   ├── FacturaRestClient.java        (@RegisterRestClient)
    │   │   │   └── FacturaRest.java              (Implementación MP Rest Client)
    │   │   ├── service/
    │   │   │   ├── ClienteService.java
    │   │   │   └── FacturaService.java
    │   │   └── rest/
    │   │       ├── FacturaResource.java
    │   │       └── SystemInfoResource.java
    │   └── resources/
    │       ├── cluster.config
    │       └── META-INF/
    │           └── microprofile-config.properties
    └── test/
        └── java/io/jettra/example/microservices/
            └── JettraStoreExampleMicroservicesTest.java
```

---

### 5.2 Creación y Configuración Maven (`pom.xml`)

Cree el proyecto Maven con empaquetado `jar`, Java 25, procesador de anotaciones `RestRepositoryProcessor`, `maven-shade-plugin` para generar el uber-jar ejecutable y `JettraTestRunner` para las pruebas automatizadas:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>io.jettra</groupId>
        <artifactId>JettraServerExamples</artifactId>
        <version>1.0.0-SNAPSHOT</version>
        <relativePath>../pom.xml</relativePath>
    </parent>

    <artifactId>JettraStoreExampleMicroservices</artifactId>
    <packaging>jar</packaging>
    <name>JettraStoreExampleMicroservices</name>

    <properties>
        <jettra.store.version>1.0-SNAPSHOT</jettra.store.version>
        <main.class>io.jettra.example.microservices.App</main.class>
    </properties>

    <dependencies>
        <!-- JettraServer Core + Jakarta + Flux (Swagger-UI) -->
        <dependency>
            <groupId>io.jettra</groupId>
            <artifactId>jettra-server-core</artifactId>
            <version>${project.version}</version>
        </dependency>
        <dependency>
            <groupId>io.jettra</groupId>
            <artifactId>jettra-server-jakarta</artifactId>
            <version>${project.version}</version>
        </dependency>
        <dependency>
            <groupId>io.jettra</groupId>
            <artifactId>jettra-server-flux</artifactId>
            <version>${project.version}</version>
        </dependency>

        <!-- Eclipse MicroProfile Rest Client & Jakarta REST API -->
        <dependency>
            <groupId>org.eclipse.microprofile.rest.client</groupId>
            <artifactId>microprofile-rest-client-api</artifactId>
            <version>3.0.1</version>
        </dependency>
        <dependency>
            <groupId>jakarta.ws.rs</groupId>
            <artifactId>jakarta.ws.rs-api</artifactId>
            <version>3.1.0</version>
        </dependency>

        <!-- JettraRest (@RestRepository + Annotation Processor) & JettraAnnotation -->
        <dependency>
            <groupId>io.jettra</groupId>
            <artifactId>JettraRest</artifactId>
            <version>${project.version}</version>
        </dependency>
        <dependency>
            <groupId>io.jettra</groupId>
            <artifactId>JettraAnnotation</artifactId>
            <version>${project.version}</version>
        </dependency>

        <!-- JettraStoreDriver & Motor JettraStore -->
        <dependency>
            <groupId>io.jettra</groupId>
            <artifactId>JettraStoreDriver</artifactId>
            <version>${jettra.store.version}</version>
        </dependency>
        <dependency>
            <groupId>io.jettra</groupId>
            <artifactId>JettraStore</artifactId>
            <version>${jettra.store.version}</version>
        </dependency>
        <dependency>
            <groupId>io.jettra</groupId>
            <artifactId>JettraMemory</artifactId>
            <version>${jettra.store.version}</version>
        </dependency>

        <!-- Ecosistema Jettra -->
        <dependency>
            <groupId>io.jettra</groupId>
            <artifactId>JettraCollections</artifactId>
        </dependency>
        <dependency>
            <groupId>io.jettra</groupId>
            <artifactId>JettraJSON</artifactId>
        </dependency>
        <dependency>
            <groupId>io.jettra</groupId>
            <artifactId>JettraJWT</artifactId>
        </dependency>
        <dependency>
            <groupId>io.jettra</groupId>
            <artifactId>JettraFlux</artifactId>
        </dependency>

        <!-- Testing con JettraTest -->
        <dependency>
            <groupId>io.jettra</groupId>
            <artifactId>JettraTest</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>

    <build>
        <plugins>
            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-compiler-plugin</artifactId>
                <version>3.13.0</version>
                <configuration>
                    <release>25</release>
                    <parameters>true</parameters>
                    <compilerArgs>
                        <arg>--enable-preview</arg>
                    </compilerArgs>
                    <annotationProcessorPaths>
                        <path>
                            <groupId>io.jettra</groupId>
                            <artifactId>JettraRest</artifactId>
                            <version>${project.version}</version>
                        </path>
                    </annotationProcessorPaths>
                    <annotationProcessors>
                        <annotationProcessor>io.jettra.rest.processor.RestRepositoryProcessor</annotationProcessor>
                    </annotationProcessors>
                </configuration>
            </plugin>

            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-surefire-plugin</artifactId>
                <version>3.5.2</version>
                <configuration>
                    <skipTests>true</skipTests>
                </configuration>
            </plugin>

            <plugin>
                <groupId>org.codehaus.mojo</groupId>
                <artifactId>exec-maven-plugin</artifactId>
                <version>3.5.1</version>
                <executions>
                    <execution>
                        <id>jettra-test</id>
                        <phase>test</phase>
                        <goals>
                            <goal>exec</goal>
                        </goals>
                        <configuration>
                            <executable>java</executable>
                            <classpathScope>test</classpathScope>
                            <arguments>
                                <argument>--enable-preview</argument>
                                <argument>--enable-native-access=ALL-UNNAMED</argument>
                                <argument>-classpath</argument>
                                <classpath/>
                                <argument>io.jettra.test.runner.JettraTestRunner</argument>
                                <argument>${project.build.testOutputDirectory}</argument>
                                <argument>${project.build.outputDirectory}</argument>
                            </arguments>
                        </configuration>
                    </execution>
                </executions>
            </plugin>
        </plugins>
    </build>
</project>
```

> **Nota importante sobre Java 25:** La opción `<parameters>true</parameters>` junto con `<annotationProcessors>` es esencial para que `RestRepositoryProcessor` conserve los nombres reales de los parámetros (`id`, `categoria`, etc.) al generar `@PathParam` y `@QueryParam`.

---

### 5.3 Configuración del Clúster y MicroProfile

#### 1. `src/main/resources/cluster.config`
Define los nodos del clúster **JettraStore** (consenso RAFT), la base de datos por defecto y las credenciales para `JettraStoreDriver`:

```properties
cluster.name=jettra-microservices-cluster
cluster.multinode.active=on
cluster.consensus.protocol=RAFT
cluster.healthcheck.timeout.ms=500

jettra.database=example_factura_db
jettra.user=admin
jettra.password=admin-jettra
jettra.role=admin

cluster.node.1.id=node-01
cluster.node.1.role=PRIMARY
cluster.node.1.ip=127.0.0.1
cluster.node.1.grpc.port=50001
cluster.node.1.rest.port=60001

cluster.node.2.id=node-02
cluster.node.2.role=SECONDARY
cluster.node.2.ip=127.0.0.1
cluster.node.2.grpc.port=50002
cluster.node.2.rest.port=60002

cluster.node.3.id=node-03
cluster.node.3.role=SECONDARY
cluster.node.3.ip=127.0.0.1
cluster.node.3.grpc.port=50003
cluster.node.3.rest.port=60003
```

#### 2. `src/main/resources/META-INF/microprofile-config.properties`
Configura el puerto HTTP de `JettraServer`, los hilos virtuales (Project Loom), el almacenamiento de `JettraSecurityDB`, los parámetros JWT y las URLs base de los clientes MicroProfile Rest Client:

```properties
mp.config.profile=microservices

# Servidor HTTP y Virtual Threads
server.host=0.0.0.0
server.port=8083
server.contextpath=/
server.virtual-threads=true

# Persistencia y JettraSecurityDB
storage.mode=JVM_RAM
data.dir=./data/jettra-microservices
security.db.path=./data/jettra-microservices/securitydb
jettra.database=example_factura_db

# Seguridad JWT
server.jwt.secret=jettra_microservices_super_secret_jwt_key_2026
server.jwt.expiration=86400000

# MicroProfile Health & Metrics
mp.health.default.readiness.empty.response=UP
mp.metrics.appName=JettraStoreExampleMicroservices
mp.metrics.tags=service=facturacion-microservices,database=example_factura_db

# Eclipse MicroProfile Rest Client
cliente-rest-client/mp-rest/url=http://localhost:8083
factura-rest-client/mp-rest/url=http://localhost:8083
```

#### 3. Cargador de Clúster (`ClusterConfigLoader.java`)
`ClusterConfigLoader` lee `cluster.config`, ordena priorizando el nodo `PRIMARY` y construye un `JettraClientConfig` listo para `JettraClient.connect(config)`:

```java
package io.jettra.example.microservices.config;

import io.jettra.driver.JettraClient;
import io.jettra.driver.config.JettraClientConfig;
import io.jettra.store.core.JettraConfigValidator;

import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

public final class ClusterConfigLoader {

    public static final String DEFAULT_DATABASE = "example_factura_db";

    public static Properties loadClusterProperties() {
        Path clusterFile = JettraConfigValidator.locateClusterConfigFile();
        return JettraConfigValidator.loadProperties(clusterFile, "/cluster.config", "/jettra.config");
    }

    public static JettraClientConfig buildClientConfig() {
        Properties props = loadClusterProperties();
        String db = System.getProperty("jettra.database", props.getProperty("jettra.database", DEFAULT_DATABASE));
        String user = System.getProperty("jettra.user", props.getProperty("jettra.user", "admin"));
        String pass = System.getProperty("jettra.password", props.getProperty("jettra.password", "admin-jettra"));
        String role = System.getProperty("jettra.role", props.getProperty("jettra.role", "admin"));

        JettraClientConfig.Builder builder = JettraClientConfig.builder()
                .credentials(user, pass)
                .role(role)
                .defaultDatabase(db);

        List<JettraConfigValidator.ClusterNodeInfo> nodes = JettraConfigValidator.parseClusterNodes(props);
        nodes.sort((a, b) -> Boolean.compare("PRIMARY".equalsIgnoreCase(b.role()), "PRIMARY".equalsIgnoreCase(a.role())));
        for (var n : nodes) {
            if (n.ip() != null && !n.ip().isBlank() && n.grpcPort() > 0) {
                builder.addClusterNode(n.ip().trim(), n.grpcPort());
            }
        }
        return builder.build();
    }
}
```

---

### 5.4 Creación de Entidades (Java 25 `record`)

Las entidades del dominio se modelan como `record` inmutables en el paquete `io.jettra.example.microservices.model`. Además de garantizar inmutabilidad y serialización directa con `JettraJSON`, `OpenApiGenerator` inspecciona sus componentes para generar esquemas y cuerpos JSON de ejemplo en Swagger-UI.

#### `Persona.java`
```java
package io.jettra.example.microservices.model;

public record Persona(String id, String name) {
}
```

#### `Cliente.java`
```java
package io.jettra.example.microservices.model;

public record Cliente(
        String jettraId,
        String ruc,
        String nombre,
        String email,
        String categoria,
        boolean activo
) {
    public Cliente withJettraId(String id) {
        return new Cliente(id, ruc, nombre, email, categoria, activo);
    }
}
```

#### `DetalleFactura.java` y `Factura.java`
```java
package io.jettra.example.microservices.model;

public record DetalleFactura(
        String sku,
        String descripcion,
        int cantidad,
        double precioUnitario,
        double subtotal
) {
    public static DetalleFactura of(String sku, String descripcion, int cantidad, double precioUnitario) {
        double sub = Math.round(cantidad * precioUnitario * 100.0) / 100.0;
        return new DetalleFactura(sku, descripcion, cantidad, precioUnitario, sub);
    }
}
```

```java
package io.jettra.example.microservices.model;

import java.util.List;

public record Factura(
        String jettraId,
        String folio,
        String clienteId,
        String clienteNombre,
        String fechaEmision,
        String estado,
        List<DetalleFactura> detalles,
        double subtotal,
        double impuesto,
        double total
) {
    public Factura withJettraId(String id) {
        return new Factura(id, folio, clienteId, clienteNombre, fechaEmision, estado, detalles, subtotal, impuesto, total);
    }

    public Factura withEstado(String nuevoEstado) {
        return new Factura(jettraId, folio, clienteId, clienteNombre, fechaEmision, nuevoEstado, detalles, subtotal, impuesto, total);
    }
}
```

---

### 5.5 Creación de Repositorios (`@Repository` y `@RestRepository`)

#### 5.5.1 Repositorio con Generación Automática de Endpoints (`@RestRepository`)

Al anotar una interfaz con `@Repository` y `@RestRepository`, el procesador `RestRepositoryProcessor` genera en tiempo de compilación la clase REST indicada en `resourceName` (en este caso `PersonaRestRepository`) dentro de `target/generated-sources/annotations/`:

```java
package io.jettra.example.microservices.restrepository;

import io.jettra.example.microservices.model.Persona;
import io.jettra.rest.annotations.PermitAll;
import io.jettra.rest.annotations.Repository;
import io.jettra.rest.annotations.RestRepository;
import io.jettra.rest.annotations.accreditation.RolesAllowed;
import java.util.List;

@Repository
@RestRepository(
        path = "/api/v1/persona",
        resourceName = "PersonaRestRepository",
        secured = true,
        rolesAllowed = {"ADMIN", "MANAGER", "USER"},
        declareRoles = {"ADMIN", "MANAGER", "USER"}
)
public interface PersonaRepository {

    Persona findById(String id);

    @PermitAll
    List<Persona> findAll();

    @RolesAllowed({"ADMIN", "MANAGER"})
    Persona save(Persona cliente);

    @RolesAllowed({"ADMIN", "MANAGER"})
    Persona update(String id, Persona cliente);

    @RolesAllowed({"ADMIN"})
    boolean deleteById(String id);

    List<Persona> findByCategoria(String categoria);

    long count();
}
```

Al compilar con `mvn compile`, `RestRepositoryProcessor` genera automáticamente `PersonaRestRepository.java` con la siguiente tabla de endpoints y políticas de acceso:

| Método en `PersonaRepository` | Verbo y Ruta Generada | Parámetros | Restricción de Acceso |
| :--- | :--- | :--- | :--- |
| `findAll()` | `GET /api/v1/persona` | — | **Público** (`@PermitAll`, sin JWT) |
| `findById(String id)` | `GET /api/v1/persona/{id}` | `@PathParam("id")` | JWT + Roles `ADMIN, MANAGER, USER` |
| `findByCategoria(String categoria)` | `GET /api/v1/persona/find-by-categoria` | `@QueryParam("categoria")` | JWT + Roles `ADMIN, MANAGER, USER` |
| `count()` | `GET /api/v1/persona/count` | — | JWT + Roles `ADMIN, MANAGER, USER` |
| `save(Persona cliente)` | `POST /api/v1/persona` | Body JSON (`Persona`) | JWT + Roles `ADMIN, MANAGER` |
| `update(String id, Persona cliente)` | `PUT /api/v1/persona/{id}` | `@PathParam("id")` + Body JSON | JWT + Roles `ADMIN, MANAGER` |
| `deleteById(String id)` | `DELETE /api/v1/persona/{id}` | `@PathParam("id")` | JWT + Rol `ADMIN` |

#### Implementación Persistente sobre JettraStore (`JettraPersonaRepository.java`)

```java
package io.jettra.example.microservices.restrepository;

import io.jettra.driver.JettraClient;
import io.jettra.example.microservices.model.Persona;
import io.jettra.store.core.JettraBucketSchema;
import io.jettra.store.core.JettraId;

import java.util.*;

public class JettraPersonaRepository implements PersonaRepository {

    public static final String ENGINE = "DOCUMENT";
    public static final String BUCKET = "Personas";

    private final JettraClient client;
    private final String database;

    public JettraPersonaRepository(JettraClient client, String database) {
        this.client = client;
        this.database = database;
    }

    public void initBucketAndIndexes() {
        List<JettraBucketSchema.AttributeRule> schema = List.of(
                new JettraBucketSchema.AttributeRule("id", "String", "NOT_NULL", "Identificador único"),
                new JettraBucketSchema.AttributeRule("name", "String", "NOT_NULL", "Nombre de la persona")
        );
        client.createBucket(database, ENGINE, BUCKET, JettraBucketSchema.StructureType.DEFINED, schema);
    }

    public void seedDefaultsIfEmpty() {
        if (count() == 0) {
            save(new Persona(null, "Ana Pérez"));
            save(new Persona(null, "Carlos Gómez"));
        }
    }

    @Override
    public Persona findById(String id) {
        if (id == null || id.isBlank()) return null;
        Map<String, Object> doc = client.findBucketRecordById(database, BUCKET, id.trim());
        return doc != null ? toRecord(doc) : null;
    }

    @Override
    public List<Persona> findAll() {
        return client.findAllBucketRecords(database, BUCKET).stream()
                .filter(Objects::nonNull)
                .map(JettraPersonaRepository::toRecord)
                .toList();
    }

    @Override
    public Persona save(Persona persona) {
        if (persona == null) throw new IllegalArgumentException("La persona no puede ser nula");
        String id = (persona.id() != null && !persona.id().isBlank())
                ? persona.id().trim()
                : JettraId.generate(database, BUCKET).toHexString();
        Persona toStore = new Persona(id, persona.name());
        client.insertBucketRecord(database, ENGINE, BUCKET, id, Map.of("id", toStore.id(), "name", toStore.name()));
        return toStore;
    }

    @Override
    public Persona update(String id, Persona persona) {
        String cleanId = id.trim();
        Persona updated = new Persona(cleanId, persona.name());
        client.upsertBucketRecord(database, ENGINE, BUCKET, cleanId, Map.of("id", updated.id(), "name", updated.name()));
        return updated;
    }

    @Override
    public boolean deleteById(String id) {
        return id != null && !id.isBlank() && client.deleteBucketRecord(database, ENGINE, BUCKET, id.trim());
    }

    @Override
    public List<Persona> findByCategoria(String categoria) {
        if (categoria == null || categoria.isBlank()) return findAll();
        String needle = categoria.trim().toLowerCase();
        return findAll().stream()
                .filter(p -> p.name() != null && p.name().toLowerCase().contains(needle))
                .toList();
    }

    @Override
    public long count() {
        return findAll().size();
    }

    private static Persona toRecord(Map<String, Object> doc) {
        Object idObj = doc.get("id") != null ? doc.get("id") : doc.get("_id");
        return new Persona(idObj != null ? String.valueOf(idObj) : null,
                doc.get("name") != null ? String.valueOf(doc.get("name")) : null);
    }
}
```

#### 5.5.2 Repositorios de Dominio con Índices (`ClienteRepository` y `JettraClienteRepository`)

Para colecciones que requieren índices `BTREE` o validación de esquema en JettraStore, defina la interfaz `@Repository` y cree el bucket con `client.createBucket(...)` y `client.createBucketIndex(...)`:

```java
package io.jettra.example.microservices.repository;

import io.jettra.example.microservices.model.Cliente;
import io.jettra.rest.annotations.PermitAll;
import io.jettra.rest.annotations.Repository;
import io.jettra.rest.annotations.accreditation.RolesAllowed;
import java.util.List;

@Repository
public interface ClienteRepository {
    Cliente findById(String id);

    @PermitAll
    List<Cliente> findAll();

    @RolesAllowed({"ADMIN", "MANAGER"})
    Cliente save(Cliente cliente);

    @RolesAllowed({"ADMIN", "MANAGER"})
    Cliente update(String id, Cliente cliente);

    @RolesAllowed({"ADMIN"})
    boolean deleteById(String id);

    List<Cliente> findByCategoria(String categoria);

    long count();
}
```

En `JettraClienteRepository.initBucketAndIndexes()` se declara el esquema `DEFINED` y el índice único por `ruc`:

```java
client.createBucket(database, "DOCUMENT", "Clientes", JettraBucketSchema.StructureType.DEFINED, schema);
if (client.getBucketIndex(database, "idx_clientes_ruc") == null) {
    client.createBucketIndex(database, "Clientes", "idx_clientes_ruc", "ruc", "BTREE", true);
}
```

---

### 5.6 Capa de Servicios de Negocio

Los servicios encapsulan validaciones, reglas de cálculo y datos semilla antes de delegar en los repositorios. Por ejemplo, `ClienteService`:

```java
package io.jettra.example.microservices.service;

import io.jettra.example.microservices.model.Cliente;
import io.jettra.example.microservices.repository.ClienteRepository;

public class ClienteService {

    private final ClienteRepository repository;

    public ClienteService(ClienteRepository repository) {
        this.repository = repository;
    }

    public Cliente crear(Cliente cliente) {
        if (cliente == null || cliente.nombre() == null || cliente.nombre().isBlank()) {
            throw new IllegalArgumentException("El nombre del cliente es obligatorio");
        }
        if (cliente.ruc() == null || cliente.ruc().isBlank()) {
            throw new IllegalArgumentException("El RUC del cliente es obligatorio");
        }
        if (cliente.email() == null || !cliente.email().contains("@")) {
            throw new IllegalArgumentException("El email del cliente es inválido");
        }
        String cat = (cliente.categoria() == null || cliente.categoria().isBlank())
                ? "ESTANDAR" : cliente.categoria().trim();
        return repository.save(new Cliente(
                cliente.jettraId(), cliente.ruc().trim(), cliente.nombre().trim(),
                cliente.email().trim(), cat, true));
    }
}
```

De igual manera, `FacturaService` calcula automáticamente el subtotal por línea, el impuesto (7%) y el total al emitir o actualizar una factura.

---

### 5.7 Creación de Servicios REST y Clientes Eclipse MicroProfile Rest Client

#### 5.7.1 Registro Automático de Recursos `@RestRepository`

Una vez que `RestRepositoryProcessor` genera `PersonaRestRepository` en tiempo de compilación, basta con instanciarlo y pasarlo a `server.registerRestResource(...)`:

```java
PersonaRestRepository personaRestRepository = new PersonaRestRepository(personaRepository);
server.registerRestResource(personaRestRepository);
```

`server.registerRestResource(...)` realiza automáticamente:
- Descubrimiento de todas las rutas `@Path`, `@GET`, `@POST`, `@PUT`, `@DELETE`, `@PATCH`.
- Priorización de rutas estáticas (`/count`, `/find-by-categoria`) antes de rutas parametrizadas (`/{id}`).
- Cumplimiento de restricciones de acceso (`@PermitAll` sin token, `@Secured` y `@RolesAllowed` con validación JWT y verificación de roles devolviendo `401` / `403`, `@DenyAll` devolviendo `403`).
- Registro automático de la clase en `server.getRegisteredRestResources()` para que `FluxModule.swagger(...)` la incorpore en **Swagger-UI** y `/openapi.json` diferenciando endpoints públicos (`🌐 Público`) de endpoints restringidos (`🔒 Requiere: ...`).

#### 5.7.2 Recursos REST de Negocio con OpenAPI (`FacturaResource.java`)

Para lógica de negocio personalizada (como anular una factura o calcular impuestos), se define un recurso con `@Path`, `@Tag`, `@Operation`, `@ApiResponse` y `@RolesAllowed`:

```java
package io.jettra.example.microservices.rest;

import io.jettra.example.microservices.model.Factura;
import io.jettra.example.microservices.service.FacturaService;
import io.jettra.rest.annotations.*;
import io.jettra.rest.annotations.accreditation.RolesAllowed;
import io.jettra.server.core.http.HttpRequest;
import io.jettra.server.core.http.HttpResponse;
import io.jettra.server.openapi.annotations.*;

import java.util.*;

@Path("/api/v1/facturas")
@Tag(name = "Microservicio de Facturación (example_factura_db)",
     description = "Emisión, consulta, actualización, anulación y eliminación de facturas")
public class FacturaResource {

    private final FacturaService facturaService;

    public FacturaResource(FacturaService facturaService) {
        this.facturaService = facturaService;
    }

    @GET
    @RolesAllowed({"ADMIN", "MANAGER", "USER"})
    @Operation(summary = "Listar facturas", description = "Filtra opcionalmente por clienteId o estado.")
    @ApiResponse(responseCode = "200", description = "Listado de facturas obtenido")
    public void listFacturas(@QueryParam("clienteId") String clienteId,
                             @QueryParam("estado") String estado,
                             HttpRequest req, HttpResponse res) {
        List<Factura> result = (clienteId != null && !clienteId.isBlank())
                ? facturaService.findByClienteId(clienteId)
                : (estado != null && !estado.isBlank() ? facturaService.findByEstado(estado) : facturaService.findAll());
        res.json(result);
    }

    @POST
    @RolesAllowed({"ADMIN", "MANAGER"})
    @Operation(summary = "Emitir nueva factura")
    public void createFactura(HttpRequest req, HttpResponse res) {
        try {
            Factura payload = req.getBodyAsJson(Factura.class);
            res.status(201).json(facturaService.emitirFactura(payload));
        } catch (Exception e) {
            res.status(400).json(Map.of("error", e.getMessage()));
        }
    }

    @PUT
    @Path("/{id}/anular")
    @RolesAllowed({"ADMIN", "MANAGER"})
    @Operation(summary = "Anular factura")
    public void anularFactura(@PathParam("id") String id, HttpRequest req, HttpResponse res) {
        facturaService.anularFactura(id)
                .ifPresentOrElse(res::json, () -> res.status(404).json(Map.of("error", "Factura no encontrada")));
    }
}
```

#### 5.7.3 Clientes Eclipse MicroProfile Rest Client (`@RegisterRestClient`)

Para consumir los endpoints desde otro microservicio o desde pruebas tipadas, se define el contrato con `@RegisterRestClient` y anotaciones Jakarta REST (`jakarta.ws.rs.*`):

```java
package io.jettra.example.microservices.repository;

import io.jettra.example.microservices.model.Cliente;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;
import java.util.List;

@RegisterRestClient(configKey = "cliente-rest-client")
@Path("/api/v1/clientes")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public interface ClienteRestClient extends AutoCloseable {

    @GET
    @Path("/{id}")
    Cliente findById(@PathParam("id") String id);

    @GET
    List<Cliente> findAll();

    @POST
    Cliente save(Cliente cliente);

    @PUT
    @Path("/{id}")
    Cliente update(@PathParam("id") String id, Cliente cliente);

    @DELETE
    @Path("/{id}")
    boolean deleteById(@PathParam("id") String id);

    @GET
    @Path("/find-by-categoria")
    List<Cliente> findByCategoria(@QueryParam("categoria") String categoria);

    @GET
    @Path("/count")
    long count();

    @Override
    default void close() {}
}
```

La clase concreta `ClienteRest implements ClienteRestClient` (y su equivalente `FacturaRest implements FacturaRestClient`) permite tanto delegación local al repositorio como llamadas HTTP remotas configuradas mediante `cliente-rest-client/mp-rest/url` en `microprofile-config.properties` o mediante `ClienteRest.create(baseUri, bearerToken)`:

```java
URI baseUri = URI.create("http://localhost:8083");
try (ClienteRest clienteClient = ClienteRest.create(baseUri, jwtToken);
     FacturaRest facturaClient = FacturaRest.create(baseUri, jwtToken)) {

    Cliente nuevo = clienteClient.save(new Cliente(
            null, "155-MP-9001", "Cliente MP RestClient", "mp@jettra.io", "ENTERPRISE", true));

    Factura emitida = facturaClient.save(new Factura(
            null, "FAC-MP-0001", nuevo.jettraId(), nuevo.nombre(), "2026-12-09", "EMITIDA",
            List.of(DetalleFactura.of("MP-01", "Servicio Rest Client", 2, 100.0)),
            200.0, 14.0, 214.0));
}
```

---

### 5.8 Clase Principal (`App.java`), Seguridad JWT y Swagger-UI

En `App.java` se integran la conexión al clúster JettraStore, los repositorios, los servicios, `JettraServer`, el registro automático de `PersonaRestRepository` y la interfaz interactiva Swagger-UI provista por `FluxModule`:

```java
// 1. Conectar al clúster JettraStore desde cluster.config
JettraClientConfig clientConfig = ClusterConfigLoader.buildClientConfig();
String database = clientConfig.getDefaultDatabase();
this.jettraClient = JettraClient.connect(clientConfig);
this.jettraClient.createDatabase(database);

// 2. Inicializar repositorios, esquemas y recursos
this.clienteRepository = new JettraClienteRepository(jettraClient, database);
this.facturaRepository = new JettraFacturaRepository(jettraClient, database);
this.personaRepository = new JettraPersonaRepository(jettraClient, database);
this.clienteRepository.initBucketAndIndexes();
this.facturaRepository.initBucketAndIndexes();
this.personaRepository.initBucketAndIndexes();

this.personaRestRepository = new PersonaRestRepository(personaRepository);

// 3. Crear e iniciar JettraServer
ServerConfig config = ServerConfig.load();
this.server = JettraServer.create(config);

setupSecurityFilter();
registerRoutes();

// Registra automáticamente /api/v1/persona con @PermitAll/@RolesAllowed/@Secured y lo expone en Swagger-UI
server.registerRestResource(personaRestRepository);

List<Class<?>> controllers = List.of(
        ClienteRest.class,
        FacturaRest.class,
        PersonaRestRepository.class,
        FacturaResource.class,
        SystemInfoResource.class
);
FluxModule.attach(server)
        .swagger("/swagger-ui", "JettraStoreExampleMicroservices API (example_factura_db)", controllers);

server.start();
```

---

### 5.9 Compilación, Ejecución y Pruebas

#### Compilar y ejecutar pruebas automatizadas (`JettraTest`)
```bash
mvn -f JettraServerExamples/pom.xml clean install
```

Durante la compilación podrá verificar el archivo generado automáticamente por `RestRepositoryProcessor` en:
`JettraStoreExampleMicroservices/target/generated-sources/annotations/io/jettra/example/microservices/restrepository/PersonaRestRepository.java`

#### Ejecutar el microservicio
```bash
java --enable-preview --enable-native-access=ALL-UNNAMED \
     -jar JettraStoreExampleMicroservices/target/JettraStoreExampleMicroservices-1.0.0-SNAPSHOT-uber.jar
```

#### Pruebas manuales con `curl` y verificación en Swagger-UI

1. **Consultar endpoint público (`@PermitAll`, sin token JWT)**:
   ```bash
   curl -i http://localhost:8083/api/v1/persona
   # HTTP/1.1 200 OK
   ```

2. **Obtener token JWT desde `JettraSecurityDB`**:
   ```bash
   TOKEN=$(curl -s -X POST http://localhost:8083/api/auth/login \
     -H "Content-Type: application/json" \
     -d '{"username":"admin","password":"admin"}' | sed -n 's/.*"rawToken":"\([^"]*\)".*/\1/p')
   ```

3. **Crear, consultar, actualizar y eliminar una persona (endpoints protegidos por `@RolesAllowed`)**:
   ```bash
   # Crear (requiere ADMIN o MANAGER -> 201 Created; con rol USER -> 403 Forbidden)
   curl -X POST http://localhost:8083/api/v1/persona \
     -H "Authorization: Bearer $TOKEN" \
     -H "Content-Type: application/json" \
     -d '{"id":"p-100","name":"Elena Torres"}'

   # Consultar conteo (requiere ADMIN, MANAGER o USER -> 200 OK; sin token -> 401 Unauthorized)
   curl http://localhost:8083/api/v1/persona/count \
     -H "Authorization: Bearer $TOKEN"

   # Actualizar (requiere ADMIN o MANAGER -> 200 OK)
   curl -X PUT http://localhost:8083/api/v1/persona/p-100 \
     -H "Authorization: Bearer $TOKEN" \
     -H "Content-Type: application/json" \
     -d '{"id":"p-100","name":"Elena Actualizada"}'

   # Eliminar (requiere solo ADMIN -> 200 OK; con MANAGER -> 403 Forbidden)
   curl -X DELETE http://localhost:8083/api/v1/persona/p-100 \
     -H "Authorization: Bearer $TOKEN"
   ```

4. **Explorar y probar desde el navegador en Swagger-UI**:
   - Interfaz interactiva: `http://localhost:8083/swagger-ui`
   - Especificación OpenAPI 3.0.0: `http://localhost:8083/openapi.json`
   - En Swagger-UI, los endpoints anotados con `@PermitAll` aparecen marcados como `🌐 Público`, mientras que los protegidos muestran su requisito de roles (`🔒 Requiere: ADMIN, MANAGER`, `🔒 Requiere: ADMIN`, etc.) y permiten acreditarse directamente mediante el panel JWT integrado.
