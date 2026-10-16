# Phase 1 Summary: Scaffolding, Logging, and Configuration

## 1. What Was Built
* **Maven Project (`pom.xml`)**:
  - Configured for **Java 17** source and target bytecode.
  - Configured for **WAR** packaging (`multicloud-backup.war`), deployed to **Apache Tomcat 10**.
  - Integrated 100% free open-source dependencies from Maven Central:
    - `jakarta.servlet:jakarta.servlet-api:6.0.0` (provided scope)
    - `com.zaxxer:HikariCP:5.1.0` (high-performance JDBC connection pool)
    - `com.mysql:mysql-connector-j:8.3.0` (MySQL JDBC driver)
    - `org.mindrot:jbcrypt:0.4` (secure password hashing)
    - `org.slf4j:slf4j-api:2.0.12` + `ch.qos.logback:logback-classic:1.5.3` (structured logging)
    - `software.amazon.awssdk:s3:2.25.16` (S3 client for Backblaze B2)
    - `com.google.apis:google-api-services-drive:v3-rev20240123-2.0.0` (Google Drive client)
    - `org.junit.jupiter:junit-jupiter:5.10.2` & `org.mockito:mockito-core:5.11.0` (testing)
* **Package Architecture**:
  - Created standard package structure under `src/main/java/edu/cool/backup/`:
    - `controller/`: Servlets and HTTP filters.
    - `dao/`: Data Access Object classes for SQL queries.
    - `service/`: Core business logic (orchestrator, watchdog, validator, restore).
    - `provider/`: Cloud storage adapters (`CloudProvider`, `B2Provider`, `DriveProvider`).
    - `model/`: Data records and entities.
    - `exception/`: Checked exceptions hierarchy.
    - `util/`: Helpers (`ConfigLoader`, `ChecksumUtil`, `DbConnectionManager`).
* **Structured Logging (`logback.xml`)**:
  - Configured dual-channel logging:
    - **Console Appender**: Formatted timestamps, thread names, log levels, and messages.
    - **Rolling File Appender**: Writes to `logs/app.log`, rolling over daily with size limits (10MB/chunk, 30 days history, 1GB total cap).
* **Configuration Loader (`ConfigLoader.java`)**:
  - Implements the brief's constraint (Rule 6): environment variables first, falling back to classpath `config.properties`.
  - Methods: `get(key)`, `get(key, fallback)`, `require(key)`, `getInt(key, fallback)`, `getLong(key, fallback)`.
  - Created `config.properties.example` template with all keys from Section 10.
* **Security & Git Hygiene (`.gitignore`)**:
  - Explicitly excludes `config.properties`, `client_secret*.json`, `tokens/`, `target/`, and `logs/`.
* **Testing & Verification (`Phase1VerificationTest.java`)**:
  - Tests logging output, configuration reading, and failure paths.

---

## 2. How It Works
1. **Configuration Precedence**:
   ```
   [ConfigLoader.get(KEY)] 
       -> 1. Check System.getenv(KEY) (OS / Docker / Tomcat environment)
       -> 2. If null or blank, check config.properties (local file on classpath)
       -> 3. If missing and require() was called, throws IllegalStateException
   ```
2. **Logging Pipeline**:
   - Application classes instantiate an SLF4J logger:
     `private static final Logger log = LoggerFactory.getLogger(MyClass.class);`
   - Logback captures log events and routes them simultaneously to standard out and `logs/app.log`.
3. **Build Pipeline**:
   - `mvn clean package` invokes Maven plugins:
     - `maven-compiler-plugin` compiles Java source to Java 17 bytecode.
     - `maven-surefire-plugin` executes all JUnit 5 test cases.
     - `maven-war-plugin` packages compiled classes, web assets (`src/main/webapp/`), and libraries into `target/multicloud-backup.war`.

---

## 3. Core Concepts & MERN Comparison

| Concept | MERN World | Java EE / Maven World (This Project) | Why It Matters |
| :--- | :--- | :--- | :--- |
| **Dependency Manifest** | `package.json` | `pom.xml` | Declares all third-party libraries, compile plugins, and packaging format. |
| **Package Manager / Runner** | `npm` / `pnpm` | `mvn` (Apache Maven) | Automatically fetches open-source dependencies from Maven Central and coordinates compilation and test runs. |
| **Environment Configuration** | `process.env` + `dotenv` (`.env`) | `System.getenv()` + `config.properties` via `ConfigLoader` | Keeps secrets out of code and enables zero-recompile deployment changes across different machines. |
| **Web Server Packaging** | Direct `node index.js` | Web Application Archive (`.war`) run inside Apache Tomcat 10 | The WAR bundles all application classes and libraries into one deployable artifact. |
| **Logging** | `winston` / `pino` | `SLF4J` (facade API) + `Logback` (engine) | Decouples logging API from logging implementation; automatically manages file rolling on disk. |
| **Unit Testing** | `Jest` / `Vitest` | `JUnit 5` + `Mockito` | Provides assertions, lifecycle hooks (`@Test`, `@BeforeEach`), and test runner integration. |

---

## 4. Acceptance Criteria & Proof
* **Criteria 1: `mvn package` builds a WAR**
  - **Result**: PASSED. Generated `target/multicloud-backup.war` (size: ~21.5 MB).
* **Criteria 2: A test log line appears in console and file**
  - **Result**: PASSED. Verified in `logs/app.log`:
    `2026-10-10 18:13:36.039 [main] INFO e.cool.backup.Phase1VerificationTest - Phase 1 verification: SLF4J + Logback is operational!`
* **Criteria 3: Failure paths verified**
  - **Result**: PASSED. Calling `ConfigLoader.require(...)` on an absent key throws `IllegalStateException`, and malformed integers gracefully return default fallbacks with a warning log.

