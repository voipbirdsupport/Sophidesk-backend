# Sophidesk V2 verification

- All 187 backend Java production sources compiled with Java 21, Lombok and an available Spring Boot 4.0.6 / Spring
  7.0.7 compatibility classpath, plus JJWT 0.13.0 and Jakarta Mail API. This is not the exact Maven build.
- Exact Maven package attempted with Maven 3.9.11 and the existing pinned Spring Boot 4.1.3 POM. Dependency retrieval
  failed at the parent POM due to connection refusal in Java's network proxy. Full Maven/JUnit suite and packaged Spring
  Boot JAR are not verified.
- PostgreSQL 16.4 disposable database successfully applied migrations V1–V16; fixture asserted SYSTEM lead creation,
  ownership propagation, active task reassignment, notification creation/supersession, and historical
  final-stage/completed-task preservation. See verification/v2-ownership-smoke.sql.
- V1–V15 SQL files checked byte-for-byte against V1.9 Updated. V27 XML checked byte-for-byte against the provided file.
- Standalone Java checks: V2 visibility 6 checks passed; UAE calendar range 4 checks passed; Graph thread policy 29
  checks passed.
- Live 3CX journal, Outlook Graph and real API end-to-end user sessions are not tested. Use the staging acceptance steps
  in V2-UPGRADE.md.
