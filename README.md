# OpenHealth App API

Kotlin 2.5, Java 25 and Spring Boot 3.5.16 WebMVC application for OpenHealth Web and the macOS clients.
Keep these sibling repositories beside this checkout.

- `openhealth/openhealth-app-emr` supplies the JSON gateway, native ClinicalRecords server, encrypted event store and database scripts.
- `openhealth-domain` supplies measurement rules and the aggregate transaction port. `openhealth-infrastructure-jdbc` provides the Spring transaction adapter. Gradle composite builds compile both from source.
- `openhealth-infrastructure-ai` supplies analysis repository implementations. Model auto-configuration is excluded.
- `openhealth-infrastructure-fhir-api` supplies the R4 parser and HTTP response adapter.
- `openhealth-web` supplies the generated TypeScript client, response validators and development proxy used by the integration test.
- `openhealth-grpc/proto` owns both v1 schemas. The contracts module generates JVM types directly from this checkout.
- `openhealth-dev-rules/docs/server.md` defines module boundaries. The build includes its local verification script.

## Modules

The executable `openhealth-api` dispatches WebMVC requests to feature-specific commands and read-only queries. `openhealth-core` contains business rules and repository contracts. `openhealth-core-infrastructure-jdbc` implements event persistence. `openhealth-contracts` generates messages and stubs. Run `./gradlew verifyArchitecture` to check module dependencies and Kotlin package boundaries.

## Run locally

Use JDK 25 and a Node version supported by the web project's lockfile. Install the web dependencies with `npm ci` in that checkout. Run `./gradlew check bootJar` here. The suite uses isolated H2 databases, test identities and random loopback ports.

For a configured local PostgreSQL instance, have the schema owner review the EMR project's `db/schema.sql` and `db/desk.sql`. No automatic schema changes run. Supply `EMR_DATABASE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `EMR_EVENT_KEY` (stable Base64 encoded 32-byte key), `EMR_ISSUER` and `EMR_AUDIENCE` through the environment. Start with `./gradlew :openhealth-api:bootRun`. Keep the existing EMR instance stopped on the same ports.

Vite forwards `/api/emr/v1/` to loopback port 8087 by default. Set `EMR_PROXY` only for a trusted target. Outside development, route this prefix through a same-origin HTTPS reverse proxy without buffering or changing binary bodies. The existing JSON read/append and desk routes share this prefix. The six clinic services accept one uncompressed binary gRPC-Web message at `/api/emr/v1/openhealth.clinic.v1.<Service>/<Method>` and return a grpc-status trailer. Port 9097 is the internal ClinicalRecords gRPC listener. The FHIR JSON routes share port 8087.

## Authorization

JWTs require issuer, audience, subject and expiry. Issue only authorized combinations of the following grants.

| Workflow | Required scopes and claims |
| --- | --- |
| Staff chart | emr.read, exact emr_patients array. Changes also require emr.write |
| Publication and addenda | Staff write plus emr.report.sign |
| Preview | Staff read plus emr.pacs.read. Match VITE_DICOM_READ_SCOPE |
| Follow-up chart | Staff access with a single emr_facilities entry |
| Assigned board | emr.followups.read, emr_facilities, emr_assignees and emr_patients arrays |
| Reception | emr.queue.read, emr_facilities and emr_departments arrays |
| Personal | emr.self.read and issuer-bound emr_self_patient string. Requests also require emr.self.write |
| Desk | emr.desk.read, emr_patients and emr_payers. Changes also require emr.desk.write |
| FHIR | fhir.read or fhir.write, with an array of fhir_patients logical IDs. Creating a server-assigned patient requires fhir.register. Directory changes require fhir.directory.write |
| Custom measurements | measurements.read or measurements.write with a measurement_members object mapping member IDs to authorized patient IDs |
| AI history | ai.read and an explicit ai_patients array. Only available when history is enabled |
| DICOMweb | emr.pacs.read for QIDO and WADO, emr.pacs.write for STOW. The archive must independently authorize each request |

## Clinical HTTP modules

- `openhealth-api-fhir` serves `/api/fhir` metadata, search, resource reads, writes, version history and atomic transaction bundles. It also serves legacy summary, history, statistics and code lookups at `/api/summary`, `/api/history`, `/api/stats` and `/api/codes`. LegacyFeeds accepts approved collection and terminology records. HAPI parses R4 structure. Full profile and terminology validation require separate validation infrastructure. Use fullUrl references within a transaction. A new patient needs an updated grant for subsequent requests.
- `openhealth-api-measurements` serves type management at `/api/measurements/types/{memberId}` and values at `/api/measurements/{memberId}/{typeId}`. Removing a type hides its readings while retaining encrypted events.
- `openhealth-api-dicom` streams the supported study, series and instance paths under `/dicom-web/studies`. It returns 503 until OPENHEALTH_PACS_URL points to a trusted DICOMweb root. The API forwards the caller's bearer token to that archive. Use only an archive trusted for the same audience. HTTPS is required outside loopback. Redirects are disabled. STOW requires a known length and a multipart/related body.

The web dev proxy defaults to the API for these routes. FHIR_PROXY and DICOMWEB_PROXY can select separate trusted gateways. Set VITE_FHIR_READ_SCOPE, VITE_DICOM_READ_SCOPE and VITE_DICOM_WRITE_SCOPE to the grants above when using browser bearer authentication. The macOS FHIR base URL is `http://127.0.0.1:8087/api/fhir`. With both macOS checkouts present, run `OPENHEALTH_SWIFT_PROBES=1 ./gradlew check bootJar` on macOS to exercise both FHIRKit implementations alongside the web client and synthetic loopback PACS.

## Infrastructure and configuration

The server version catalog is distributed with the rules repository. The Spring Security module owns HTTP and native gRPC authentication. Application services receive ClinicalIdentity without the token. JPA projects the existing emr_chart view. JDBC writes use the same transaction manager. Keep DDL generation disabled for every deployment profile.

| Property | Default | Meaning |
| --- | --- | --- |
| openhealth.storage.mode | inline | inline, file or s3 |
| openhealth.storage.threshold | 1048576 | Serialized event size in bytes that triggers external storage |
| openhealth.storage.directory | unset | Absolute, private directory for file mode |
| openhealth.storage.s3.endpoint | unset | S3-compatible endpoint, otherwise SDK region endpoint |
| openhealth.storage.s3.region | required for s3 | Signing region |
| openhealth.storage.s3.bucket | required for s3 | Existing private bucket |
| openhealth.storage.s3.prefix | events | Dedicated prefix of slash-separated letters, digits, underscores or hyphens |
| openhealth.storage.s3.path-style | true | Set false for virtual-host addressing |
| openhealth.cache.redis-url | unset | Optional Redis L2, use rediss outside loopback |
| openhealth.analysis.history-enabled | false | Read existing job and report statuses |

Example for a local S3-compatible service with an existing bucket and credentials supplied separately through the AWS SDK credential provider chain.

```properties
openhealth.storage.mode=s3
openhealth.storage.s3.endpoint=http://127.0.0.1:9000
openhealth.storage.s3.region=us-east-1
openhealth.storage.s3.bucket=openhealth-local
openhealth.storage.s3.path-style=true
```

Use HTTPS outside loopback and grant only GetObject, PutObject and DeleteObject within the dedicated prefix. The service must support signed requests and conditional PUT with If-None-Match. No bucket is created. The file and S3 adapters receive only ciphertext under random ULIDs. Existing inline ciphertext remains readable. The encrypted database reference binds each object to its stream, revision, length and digest. The object is written before the database row. A confirmed rollback triggers best-effort removal. A process crash, ambiguous commit or failed deletion can leave an unreferenced object. Reconcile against verified database references before cleanup. Do not expire objects independently. Preserve the key, storage location and prefix with the database. Changing providers requires copying referenced objects and verifying replay. The standalone EMR supports inline events only.

Caffeine stores up to 10,000 opaque cursor records. Optional Redis shares cursor metadata across instances. Use a private deployment per environment. A Redis outage leaves local paging available. Clients may need to restart a page sequence after a cache miss. No chart contents or tokens from the identity provider are cached.

With the shared JDBC and AI schemas provisioned by the database owner, enable history to read `GET /api/ai/{patient}/jobs` and `GET /api/ai/{patient}/reports`. Both accept page starting at 1 and size from 1 through 100. The response contains page, total and items with id, version and status. The API does not dispatch jobs or return model inputs or answers.

## Data flow and limits

The MVC adapter validates framing and JWTs. Application handlers coordinate commands and queries. BodyLedger and ReportLedger enforce revision and publication rules. EncryptedJournal appends events under reserved stream IDs with optimistic concurrency and replays the emr_chart view. After ABORTED refresh the chart. Reuse a request ID only for an identical retry. Paging cursors expire after five minutes. By default they are process-local. A projection change can require a fresh first page.

ClinicalFeeds is an in-process adapter boundary for authorized study metadata, previews, screening results, eligible visits, facility queues, appointments, expiring subject-bound offers, released messages and visibility snapshots. No live source adapters are configured. Personal views require explicit release snapshots. Slots require distinct IDs for new availability. Confirmation requests only record intent. Notifications record prior contact without sending anything. The single clinic time zone defaults to Asia/Seoul via clinic.zone.

Full stream replay includes previous PDF and preview payloads. This implementation targets small local datasets. Validate real provider claims, source synchronization, concurrent load, database permissions and retention before any deployment.
