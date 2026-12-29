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

## Bounded contexts and event delivery

The application ships one Boot JAR with four selectable HTTP roles and a worker. Set OPENHEALTH_SERVICE and a distinct SERVER_PORT per process. The default all role preserves existing endpoints. Route by these paths at the gateway.

| Role | Routes |
| --- | --- |
| records | BodyCompositionService, legacy EMR JSON and native gRPC, FHIR, custom measurements, read-only analysis |
| imaging | ImagingService, ImagingReportService, /dicom-web |
| care | ReceptionService, FollowUpService |
| personal | PatientRecordsService |
| worker | No public clinical HTTP routes |

The API compiles common clinic classes in openhealth-api-kernel. Separate records, imaging, care and personal modules compile the existing feature packages exactly once. The native loopback gRPC server runs only for records and all.

### Deployment

1. Keep the unprofiled application for inline local use. For a distributed installation review [clinical-events.sql](openhealth-infrastructure-events/src/main/resources/db/clinical-events.sql) and [saga-participant.sql](openhealth-infrastructure-events/src/main/resources/db/saga-participant.sql). The server never installs tables, queues or topics. Deploy all writers with the outbox enabled before starting backfill.
2. Provision Kafka topic openhealth.clinical.v1 with a stable partition count. Use a replicated broker configuration, topic ACLs and the Spring Kafka TLS and authentication settings. Set SPRING_KAFKA_BOOTSTRAP_SERVERS. Create [pgmq](https://pgmq.github.io/pgmq/latest/api/sql/functions/) queue clinical_events in the same PostgreSQL database. For Saga also provision queues saga_records, saga_imaging, saga_care, saga_personal and saga_replies and the topics listed by openhealth-app-saga-api.
3. Run each HTTP role with SPRING_PROFILES_ACTIVE=msa and a distinct OPENHEALTH_SAGA_INSTANCE_ID. This enables clinical outbox writes and Saga participation. For clinical events alone set openhealth.events.enabled=true and leave Saga disabled. The standard Spring Kafka producer transaction prefix on the Saga coordinator must also be unique when configured.
4. Run a separate process with SPRING_PROFILES_ACTIVE=worker and OPENHEALTH_MONGO_URI. This enables Kafka dispatch, local pgmq fallback and MongoDB projection. Set openhealth.events.pgmq=false where pgmq is unavailable. Configure openhealth.events.topic, openhealth.events.group, openhealth.events.concurrency and openhealth.events.queue consistently. Scale worker replicas to process independent stream heads concurrently. Set openhealth.mongo.enabled=true on read-serving replicas using the same MongoDB database. Set openhealth.mongo.backfill=true on a single worker for an explicit replay of older history and turn it off after completion.
5. Use a private MongoDB database (openhealth by default), TLS, authenticated connections and a compound index on clinical_events(stream, revision, part). Keep access to the original encryption key and any external blobs. Without the latest complete contiguous history, or on a MongoDB outage, queries use PostgreSQL. Command transactions always read from PostgreSQL.

Every EMR event append, including FHIR and measurement changes, stores an opaque StreamCommitted envelope in the same transaction. The first event ULID is the partition key. The notice contains the event ID, context, revision and timestamp. The worker validates it against the outbox and reads the encrypted payload locally. MongoDB holds ordered encrypted chunks and supports idempotent replay. This is a read replica for stream projections. The clinical worker requires access to the source database, and an independent subscriber can consume the notification without database credentials.

Delivery is at least once. Only acknowledged Kafka messages advance the stream head. On broker failure the retry update and optional pgmq enqueue share a short database transaction. Later revisions can also reach the local projection through the fallback. The outbox keeps retrying Kafka for other service groups. An inbox key suppresses duplicate delivery within a subscriber group. Retain outbox metadata through the replay window. Inspect undelivered rows, attempts, active queues and consumer lag. No automatic deletion of history is configured.

The optional Saga participant reserves explicit opaque resource keys under a local uniqueness constraint. Compute and compensate actual application changes through dedicated business handlers before exposing other workflow types. The shared pgmq fallback for Saga requires the coordinator and participant tables to be accessible through the same PostgreSQL database. See the sibling Saga README for authentication and deployment.

### Integration tests

For the pgmq tests set PGMQ_TEST_SQL to the unmodified [v1.5.1 SQL distribution](https://github.com/pgmq/pgmq/blob/v1.5.1/pgmq-extension/sql/pgmq.sql). Tests verify its digest and execute it only on disposable PostgreSQL. Run `OPENHEALTH_SWIFT_PROBES=1 ./gradlew check bootJar` and repeat `./gradlew check bootJar` in the Saga checkout. Integration tests use a local Kafka KRaft broker, disposable PostgreSQL and an in-memory MongoDB wire server. No production credentials are required.

## Redis Streams failover

Kafka remains primary. Opt in on the projection worker with `openhealth.events.redis=true` and on both the coordinator and participating services with `openhealth.saga.redis=true`. Supply `openhealth.streams.url` from a secret and use the same deployment-specific `openhealth.streams.prefix` everywhere. The default prefix is `openhealth`. The cache connection is independent. Use a dedicated Redis 7+ instance with durable storage, no eviction and restricted access. Use TLS outside local tests.

When both alternatives are enabled, failed Kafka sends go to Redis Streams first. A Redis write error falls through to pgmq. Disable `openhealth.events.pgmq` and `openhealth.saga.pgmq` where those queues are unavailable. Drain pending items before switching off any consumer. Successful Redis writes are not mirrored to pgmq. An unavailable consumer can leave work pending until recovery. Kafka retries continue for clinical events.

Each deployment owns streams ending in `clinical:<subscriber>`, `saga:<participant>` and `saga:replies`. One group per key consumes Base64 Protobuf field `proto`. Never attach a second group to a key. After successful handling the consumer atomically acknowledges and deletes the entry. Pending entries idle for 60 seconds can be reclaimed. Monitor pending age and length, repeated handler failures, outbox attempts and Redis memory. Failed items remain pending for investigation. Keep streams available until the backlog is empty.

### Failure review

The relay previously waited for Kafka while holding SQL row locks and could schedule a retry in the past. It now claims a head for 30 seconds, releases the transaction before Kafka I/O and checks the attempt number when recording the outcome. Retry delays start after failure. Due heads take priority over staging later revisions. Multiple attempts can still publish the same event. Redis and SQL have independent commit points and inbox deduplication remains mandatory.

Set `REDIS_TEST_SERVER` to the absolute path of a local redis-server executable to run disposable loopback tests. The suite checks abandoned entries, stale claims, SQL rollback, fallback and duplicate Kafka replay. No existing Redis database is used.
