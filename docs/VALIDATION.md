# Validation

## Checks performed during project preparation

- Java sources compiled successfully using the Java compiler API from the available OpenJDK 21 runtime, with source and target level 17. The runtime did not include the Java 17 platform signature archive, so this is not a full Maven/JDK 17 build.
- Python's SQLite engine executed the actual schema and seed files.
- SQL-only tests verified sample counts and revenue, foreign key integrity, duplicate names, negative inventory, restricted deletion, composite-key protection, five explicitly defined indexes, all seven report queries extracted directly from Store.java, report values, and rollback of a partial sale using the same SQL operations.
- The ZIP was checked for archive integrity.

## Tests for your local machine

Run:

```
mvn clean package
java -jar target/stockdesk.jar --self-test
java -jar target/stockdesk.jar
```

The Java self-test uses a disposable database and is intended to exercise the real JDBC driver, CRUD and transaction paths. The runtime used to prepare these files did not have Maven, the SQLite JDBC dependency or a graphical desktop, so a Maven dependency build, actual JDBC self-test execution and interactive Swing runtime verification were not performed here. They must be verified after Maven downloads the dependencies on your machine.
