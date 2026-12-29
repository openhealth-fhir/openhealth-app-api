const assert = require("node:assert/strict");
const { promisify } = require("node:util");
const run = promisify(require("node:child_process").execFile);
const fs = require("node:fs");
const path = require("node:path");
module.exports = async (vite, base) => {
  global.location = new URL(base);
  const { parsePage, resources } = await vite.ssrLoadModule(
    "/src/emr/clinical.ts",
  );
  const { nextFhirPath } = await vite.ssrLoadModule("/src/lib/fhir.ts");
  const fhir = "/api/fhir";
  async function call(
    method,
    route,
    data,
    status = 200,
    token = "r4",
    headers = {},
  ) {
    const res = await fetch(base + route, {
      method,
      headers: {
        "Content-Type": "application/json",
        Authorization: "Bearer " + token,
        ...headers,
      },
      body: data && JSON.stringify(data),
    });
    const text = await res.text();
    assert.equal(
      res.status,
      status,
      method + " " + route + " " + text.slice(0, 160),
    );
    return text ? JSON.parse(text) : null;
  }
  const get = (route, status, token) => call("GET", route, null, status, token);
  const patient = {
    resourceType: "Patient",
    name: [{ family: "Synthetic", given: ["Test"] }],
    identifier: [{ system: "urn:sample", value: "xyz" }],
  };
  await get(fhir + "/Patient", 403, "reader");
  await call("PUT", fhir + "/Patient/p1", patient);
  await call("PUT", fhir + "/Patient/p2", { resourceType: "Patient" });
  const meta = await get(fhir + "/metadata");
  assert.equal(meta.fhirVersion, "4.0.1");
  assert.equal(meta.rest[0].resource.length, 22);
  const results = await get(fhir + "/Patient?identifier=urn%3Asample%7Cxyz");
  assert.equal(results.entry[0].resource.id, "p1");
  assert.equal((await get(fhir + "/Patient?_count=0")).total, 2);
  const first = await get(fhir + "/Patient?_count=1");
  const next = nextFhirPath(first, "Patient", "Patient?_count=1");
  const last = await get(fhir + "/" + next);
  assert.notEqual(last.entry[0].resource.id, first.entry[0].resource.id);
  await get(fhir + "/Patient/p2", 404, "limited");
  await get(fhir + "/Observation?patient=p2", 403, "limited");
  const reference = "Patient/p1";
  const rows = {};
  for (const kind of resources) {
    const body = {
      resourceType: kind,
      [kind === "AllergyIntolerance" ? "patient" : "subject"]: { reference },
    };
    if (kind === "Observation")
      Object.assign(body, {
        status: "final",
        effectiveDateTime: new Date().toISOString(),
        category: [{ coding: [{ code: "vital-signs" }] }],
        code: { coding: [{ code: "X", display: "Test" }] },
        valueQuantity: { value: 12, unit: "kg" },
      });
    rows[kind] = await call("POST", fhir + "/" + kind, body, 201);
    const result = await get(fhir + "/" + kind + "?patient=p1&_count=100");
    assert.equal(parsePage(result, kind, "p1").items[0].id, rows[kind].id);
  }
  if (
    process.platform === "darwin" &&
    process.env.OPENHEALTH_SWIFT_PROBES === "1"
  ) {
    for (const client of ["openhealth-macos-app", "openhealth-macos-emr"]) {
      const dir = path.resolve("../../" + client + "/Sources/FHIRKit");
      const out = path.resolve("build", client + "-probe");
      await run("swiftc", [
        "-parse-as-library",
        ...fs
          .readdirSync(dir)
          .filter((f) => f.endsWith(".swift"))
          .map((f) => path.join(dir, f)),
        "src/test/web/FhirProbe.swift",
        "-o",
        out,
      ]);
      await run(out, [base + fhir]);
    }
  }
  const summary = (await get("/api/summary/p1")).data;
  assert.equal(summary.vitalSigns.Test.latest, 12);
  assert.equal((await get("/api/summary")).data.patientId, "p1");
  for (const period of ["day", "week", "month"])
    assert.equal(
      (await get("/api/stats?patientId=p1&period=" + period)).periods[0].metrics
        .Test.avg,
      12,
    );
  assert.equal((await get("/api/history")).data[0].source, "fixture");
  for (const kind of ["diagnosis", "medication"]) {
    assert.equal((await get("/api/codes/" + kind + "/XYZ")).data.cached, true);
    assert.equal(
      (await get("/api/codes/" + kind + "/UNKNOWN")).data.cached,
      false,
    );
  }
  const tested = new Set([...resources, "Patient"]);
  for (const { type } of meta.rest[0].resource) {
    if (tested.has(type)) continue;
    const directory = ["Organization", "Practitioner", "Location"].includes(
      type,
    );
    const field = [
      "Immunization",
      "ExplanationOfBenefit",
      "FamilyMemberHistory",
      "RelatedPerson",
    ].includes(type)
      ? "patient"
      : "subject";
    const data = directory
      ? { resourceType: type }
      : { resourceType: type, [field]: { reference } };
    const row = await call("POST", fhir + "/" + type, data, 201);
    assert.equal(
      (await get(fhir + "/" + type + "/" + row.id)).resourceType,
      type,
    );
    assert.equal((await get(fhir + "/" + type)).total, 1);
    await call("DELETE", fhir + "/" + type + "/" + row.id, null, 204);
    tested.add(type);
  }
  assert.equal(tested.size, 22);
  const obs = fhir + "/observations/" + rows.Observation.id;
  const updated = await call("PUT", obs, {
    ...rows.Observation,
    status: "amended",
  });
  assert.equal(updated.meta.versionId, "2");
  await call("PUT", obs, rows.Observation, 409);
  assert.equal((await get(obs + "/_history/1")).status, "final");
  await call(
    "PUT",
    obs,
    { ...updated, subject: { reference: "Patient/p2" } },
    400,
  );
  const bundle = {
    resourceType: "Bundle",
    type: "transaction",
    entry: [
      { resource: { resourceType: "CarePlan", subject: { reference } } },
      {
        resource: {
          resourceType: "DocumentReference",
          subject: { reference: "Patient/p3" },
        },
      },
    ],
  };
  await call("POST", fhir, bundle, 403);
  assert.equal((await get(fhir + "/CarePlan")).total, 0);
  bundle.entry[1].resource.subject.reference = reference;
  const saved = await call("POST", fhir, bundle);
  assert.equal(saved.entry.length, 2);
  for (const entry of saved.entry) {
    const url = fhir + "/" + entry.response.location;
    const resource = await get(url);
    await call("PUT", url, resource);
    await call("DELETE", url, null, 204);
    await get(url, 410);
  }
  await call("DELETE", obs, null, 204);
  const types = "/api/measurements/types/family";
  const type = (await call("POST", types, { name: "Custom", unit: "m" })).data;
  const path1 = "/api/measurements/family/" + type.id;
  assert.equal(
    (await call("PUT", types + "/" + type.id, { unit: "cm" })).data.name,
    "Custom",
  );
  await call("POST", path1, { value: 0 });
  await call("POST", path1, {
    value: "1.23456",
    measuredAt: "2020-01-01T00:00:00Z",
  });
  assert.equal((await get(path1 + "?limit=1")).data[0].value, "0.0000");
  assert.equal((await get(path1)).data[1].value, "1.2346");
  assert.equal((await get(types)).data[0].measurement_count, "2");
  await call("POST", "/api/measurements/other/" + type.id, { value: 2 }, 404);
  await call("DELETE", types + "/" + type.id);
  assert.equal((await get(path1)).data.length, 0);

  const newPatient = "urn:uuid:01e16b1d-f839-4858-be73-da61e6ac6dcb";
  const registration = {
    resourceType: "Bundle",
    type: "transaction",
    entry: [
      { fullUrl: newPatient, resource: { resourceType: "Patient", id: "p1", active: true } },
      { resource: { resourceType: "CarePlan", subject: { reference: newPatient } } },
    ],
  };
  await call("POST", fhir, registration, 403);
  const created = await call("POST", fhir, registration, 200, "registrar");
  assert.equal(created.entry.length, 2);
  assert.notEqual(created.entry[0].response.location, "Patient/p1");
  for (const entry of created.entry) {
    const res = await fetch(base + fhir + "/" + entry.response.location, {
      headers: { Authorization: "Bearer registrar" },
    });
    assert.ok([403, 404].includes(res.status), "registration grants must expire");
  }

  const jobs = await get("/api/ai/p1/jobs", 200, "audit");
  assert.equal(jobs.total, 1);
  assert.equal(jobs.items[0].status, "PENDING");
  assert.deepEqual(Object.keys(jobs.items[0]).sort(), ["id", "status", "version"]);
  assert.equal((await get("/api/ai/p1/reports", 200, "audit")).total, 0);
  await get("/api/ai/p2/jobs", 403, "audit");
  await get("/api/ai/p1/jobs", 403);
  await get("/api/ai/p1/jobs?size=101", 400, "audit");
  const studies = base + "/dicom-web/studies";
  const headers = { Authorization: "Bearer staff" };
  assert.equal((await fetch(studies, {headers: {Authorization: "Bearer self"}})).status, 403);
  assert.equal((await fetch(studies + "/invalid/series", {headers})).status, 400);
  for (const path of ["?limit=4&StudyInstanceUID=1.2", "/1.2/series", "/1.2/series/1.3/instances"]) {
    const result = await fetch(studies + path, {headers});
    assert.equal(result.status, 200, path);
    assert.deepEqual(await result.json(), [{}]);
  }
  const instance = await fetch(studies + "/1.2/series/1.3/instances/1.2.3", {headers});
  assert.equal(instance.headers.get("content-type"), "application/dicom");
  assert.equal(Buffer.from(await instance.arrayBuffer()).subarray(128).toString(), "DICM");
  const stored = await fetch(studies, {
    method: "POST",
    headers: {...headers, "Content-Type": 'multipart/related; type="application/dicom"; boundary=sample'},
    body: "--sample\r\nContent-Type: application/dicom\r\n\r\nfixture-file\r\n--sample--\r\n",
  });
  assert.equal(stored.status, 200, "STOW");
  assert.deepEqual(await stored.json(), [{}]);
};
