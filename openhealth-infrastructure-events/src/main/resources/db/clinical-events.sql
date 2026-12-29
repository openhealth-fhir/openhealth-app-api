-- Review and apply after emr_event. No startup DDL.
CREATE TABLE oh_clinical_outbox (
  event_id CHAR(26) PRIMARY KEY REFERENCES emr_event(event_id),
  stream_key CHAR(26) NOT NULL,
  revision INTEGER NOT NULL,
  envelope BYTEA NOT NULL,
  available_at BIGINT NOT NULL,
  attempts INTEGER NOT NULL DEFAULT 0,
  queued BOOLEAN NOT NULL DEFAULT FALSE,
  delivered BOOLEAN NOT NULL DEFAULT FALSE,
  UNIQUE(stream_key, revision)
);
CREATE INDEX oh_clinical_due ON oh_clinical_outbox(delivered, available_at, event_id);
CREATE TABLE oh_clinical_inbox (
  subscriber VARCHAR(128) NOT NULL,
  event_id CHAR(26) NOT NULL,
  PRIMARY KEY(subscriber, event_id)
);
CREATE TABLE oh_clinical_head (
  subscriber VARCHAR(128) NOT NULL,
  stream_key CHAR(26) NOT NULL,
  revision INTEGER NOT NULL,
  context_name VARCHAR(24) NOT NULL,
  PRIMARY KEY(subscriber, stream_key)
);
