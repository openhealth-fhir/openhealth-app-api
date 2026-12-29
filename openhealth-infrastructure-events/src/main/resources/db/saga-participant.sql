-- Each participant owns its reservations. Install in its local database.
CREATE TABLE oh_bc_step (
  participant VARCHAR(16) NOT NULL, saga_id VARCHAR(26) NOT NULL, step_no INT NOT NULL,
  resource_key VARCHAR(64) NOT NULL, status VARCHAR(12) NOT NULL,
  PRIMARY KEY(participant, saga_id, step_no)
);
CREATE TABLE oh_bc_claim (
  participant VARCHAR(16) NOT NULL, resource_key VARCHAR(64) NOT NULL,
  saga_id VARCHAR(26) NOT NULL, step_no INT NOT NULL,
  PRIMARY KEY(participant, resource_key)
);
