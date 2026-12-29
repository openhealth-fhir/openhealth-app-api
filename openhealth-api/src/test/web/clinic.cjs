const assert = require("node:assert/strict");
const { createRequire } = require("node:module");
const path = require("node:path");
const web = path.resolve("../../openhealth-web/package.json");
const load = createRequire(web)("jiti").createJiti(web);
const { clinicClients } = load("./src/emr/clinicRpc.ts");
const { readPanels, readStudyPage, readImaging } = load(
  "./src/emr/clinicCollections.ts",
);
const { resolveRecord } = load("./src/emr/bodyIdentity.ts");
const { validateList } = load("./src/emr/followUpModel.ts");
const { appointmentPage } = load("./src/emr/patient/appointments.ts");
const { acceptedPublication } = load("./src/emr/reportPublication.ts");
const { priorReports } = load("./src/emr/reportHistoryModel.ts");
const upstream = "http://127.0.0.1:" + process.argv[2];
const calls = new Set();
const originalFetch = global.fetch;
global.fetch = (input, options) => {
  calls.add(new URL(input).pathname);
  return originalFetch(input, options);
};
async function exercise(url) {
  const client = (token) =>
    clinicClients(url, token, new AbortController().signal);
  const staff = client("staff"),
    self = client("self"),
    reader = client("reader");
  const { body, imaging, reports, follow, reception, options } = staff;
  const { patient } = self;
  const patientId = "p1",
    studyUid = "1",
    q = { patientId };
  const revision = (expectedVersion = 0) => ({
    patientId,
    expectedVersion,
    requestId: crypto.randomUUID(),
    reason: "revision",
  });
  const reject = (action, code) =>
    assert.rejects(action, (e) => e.code === code);

  const path = url + "/openhealth.clinic.v1.BodyCompositionService/List";
  const post = {
    method: "POST",
    headers: { "content-type": "application/grpc-web+proto" },
    body: new Uint8Array([0, 0]),
  };
  assert.equal((await fetch(path, post)).status, 401);
  post.headers.authorization = "Bearer staff";
  assert.match(await (await fetch(path, post)).text(), /grpc-status: 3/);
  await reject(body.list({ patientId: "other" }, options), 7);
  await reject(self.body.list(q, self.options), 7);
  await reject(staff.patient.readMyRecords({}, options), 7);
  const input = createRequire(web)("@bufbuild/protobuf").create(
    load("./src/emr/clinic_pb.ts").BodyInputSchema,
    {
      source: "meter",
      deviceId: "device",
      testId: "test",
      measuredAt: "2026-01-01T09:00:00+09:00",
      values: [{ metric: 1, unit: "kg", decimalValue: "71" }],
    },
  );
  const cmd = { revision: revision(), input };
  await reject(reader.body.record(cmd, reader.options), 7);
  const created = await body.recordOrMatch(cmd, options);
  const p = resolveRecord(
    created,
    patientId,
    cmd.revision.requestId,
    input,
  ).panel;
  assert.deepEqual(await body.recordOrMatch(cmd, options), created);
  assert.equal(
    (await body.recordOrMatch({ ...cmd, revision: revision() }, options))
      .outcome,
    2,
  );
  const panelId = p.panelId;
  const correction = {
    revision: revision(1),
    panelId,
    input: { ...input, targetWeightKg: "67" },
  };
  assert.equal((await body.correct(correction, options)).version, 2);
  await reject(
    body.correct({ ...correction, revision: revision(1) }, options),
    10,
  );
  assert.equal(
    (await body.void({ panelId, revision: revision(2) }, options)).voided,
    true,
  );
  const history = await body.listRevisions(
    { ...q, panelId, expectedVersion: 3 },
    options,
  );
  assert.deepEqual(
    history.prior.map((x) => x.version),
    [2, 1],
  );
  await body.record(
    { revision: revision(), input: { ...input, source: "manual", testId: "" } },
    options,
  );
  assert.equal((await readPanels(staff, patientId)).panels.length, 2);
  const { page } = await body.list({ ...q, page: { limit: 1 } }, options);
  const next = {
    ...q,
    page: { limit: 1, token: page.nextToken, snapshotId: page.snapshotId },
  };
  assert.equal((await body.list(next, options)).page.number, 2);
  await reject(reader.body.list(next, reader.options), 10);
  assert.equal((await readStudyPage(staff, patientId)).studies.length, 1);
  const { detail } = await readImaging(staff, patientId, studyUid);
  const frame = detail.keyImages[0];
  assert.equal(
    (await imaging.readFramePreview({ ...q, studyUid, frame }, options))
      .gray8[0],
    45,
  );
  await imaging.saveAnnotationRevision(
    { revision: revision(), input: { studyUid, frame, label: "test" } },
    options,
  );
  const reportInput = {
    studyUid,
    impression: "synthetic",
    findings: [{ text: "test", frames: [frame] }],
  };
  let r = await reports.saveDraft(
    {
      revision: revision(),
      input: reportInput,
      newPdf: Buffer.from("%PDF-1.7\n%%EOF"),
    },
    options,
  );
  const reportId = r.reportId;
  const change = (method, fields = {}) =>
    reports[method](
      { reportId, revision: revision(r.version), ...fields },
      options,
    );
  const pdf = await reports.readAttachment(
    {
      ...q,
      studyUid,
      reportId,
      version: 1,
      attachmentRef: r.input.attachmentRefs[0],
    },
    options,
  );
  assert.ok(pdf.pdf.length);
  for (const method of ["publishPreliminary", "issue"]) {
    const reply = await change(method);
    assert.ok(acceptedPublication(method, r, reply));
    r = reply;
  }
  r = await change("amend", { input: r.input });
  r = await change("appendAddendum", { addendumText: "new" });
  r = await change("acknowledge", { acknowledgeVersion: r.contentVersion });
  const rev = revision(r.version);
  r = await change("recordNotification", {
    revision: rev,
    notification: {
      requestId: rev.requestId,
      contentVersion: r.contentVersion,
      recipient: "test",
      channel: "phone",
      sentAt: new Date().toISOString(),
    },
  });
  const all = await reports.readHistory(
    { ...q, studyUid, reportId, expectedVersion: r.version },
    options,
  );
  assert.equal(priorReports(all, r).length, 6);
  const list = validateList(await follow.listFollowUps(q, options), patientId);
  const source = list.sources.find((x) => x.recordId === "screen");
  await follow.readScreeningResult(
    { ...q, screeningId: "screen", version: 1 },
    options,
  );
  const task = await follow.changeFollowUp(
    {
      source,
      revision: revision(),
      action: 1,
      assignee: "staff",
      dueDate: "2026-02-01",
    },
    options,
  );
  assert.equal(
    (await follow.listAssignedFollowUps({ facilityId: "f" }, options))
      .openCount,
    1,
  );
  await follow.changeFollowUp(
    { source, taskId: task.taskId, revision: revision(1), action: 4 },
    options,
  );
  assert.equal(
    (
      await reception.listQueue(
        { facilityId: "f", serviceDate: "2026-01-01" },
        options,
      )
    ).tickets.length,
    1,
  );
  for (const key of ["readMyRecords", "listMyMessages", "listMyReleases"])
    assert.equal((await patient[key]({}, self.options)).patientId, patientId);
  const appts = await patient.listMyAppointments({}, self.options);
  appointmentPage(appts);
  const booking = {
    offerId: "offer",
    slotId: "slot",
    slotVersion: 1,
    action: 1,
    requestId: crypto.randomUUID(),
  };
  const receipt = await patient.changeMyAppointment(booking, self.options);
  assert.deepEqual(
    await patient.changeMyAppointment(booking, self.options),
    receipt,
  );
  await reject(
    patient.changeMyAppointment(
      { ...booking, requestId: crypto.randomUUID() },
      self.options,
    ),
    5,
  );
  const confirm = {
    appointmentId: "visit",
    expectedVersion: 1,
    requestId: crypto.randomUUID(),
  };
  assert.ok(
    (await patient.requestVisitConfirmation(confirm, self.options)).reference,
  );
  await reject(
    patient.requestVisitConfirmation(
      { ...confirm, requestId: crypto.randomUUID() },
      self.options,
    ),
    9,
  );
  const expected = load("./src/emr/clinic_pb.ts").file_clinic.services.flatMap(
    (s) => s.methods.map((m) => "/api/emr/v1/" + s.typeName + "/" + m.name),
  );
  assert.deepEqual([...calls].sort(), expected.sort());
}
async function main() {
  process.env.EMR_PROXY = process.env.FHIR_PROXY = process.env.DICOMWEB_PROXY = upstream;
  const vite = await import(createRequire(web).resolve("vite"));
  const config = await vite.loadConfigFromFile(
    { command: "serve", mode: "test" },
    path.resolve("../../openhealth-web/vite.config.ts"),
  );
  const proxy = config.config.server.proxy["/api/emr/v1/"];
  assert.equal(proxy.target, upstream);
  const server = await vite.createServer({
    root: path.dirname(web),
    resolve: config.config.resolve,
    configFile: false,
    envDir: false,
    publicDir: false,
    optimizeDeps: { noDiscovery: true },
    server: {
      host: "127.0.0.1",
      port: 0,
      watch: null,
      proxy: config.config.server.proxy,
    },
  });
  try {
    await server.listen();
    await exercise(
      "http://127.0.0.1:" + server.httpServer.address().port + "/api/emr/v1",
    );
    await require("./records.cjs")(
      server,
      "http://127.0.0.1:" + server.httpServer.address().port,
    );
  } finally {
    await server.close();
  }
}
main().catch((e) => {
  console.error(e);
  process.exitCode = 1;
});
