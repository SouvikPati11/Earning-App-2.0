import assert from "node:assert/strict";
import crypto from "node:crypto";
import test from "node:test";
import {
  EXPECTED_PROJECT_ID,
  IAM_ADMIN_PERMISSIONS,
  REQUIRED_PERMISSIONS,
  computeRequiredRoles,
  mergeLeastPrivilegeBindings,
  runPreflight,
  validateServiceAccountJson,
} from "./firebase-iam-preflight.mjs";

const { privateKey } = crypto.generateKeyPairSync("rsa", { modulusLength: 2048 });
const TEST_PEM = privateKey.export({ type: "pkcs8", format: "pem" });

function makeSaJson({ projectId = EXPECTED_PROJECT_ID, email = "deployer@lifereset-e709f.iam.gserviceaccount.com" } = {}) {
  return JSON.stringify({
    type: "service_account",
    project_id: projectId,
    client_email: email,
    private_key: TEST_PEM,
    token_uri: "https://oauth2.googleapis.com/token",
  });
}

function makeLogger() {
  const lines = [];
  return {
    lines,
    log: (m) => lines.push(String(m)),
    warn: (m) => lines.push(String(m)),
    error: (m) => lines.push(String(m)),
  };
}

function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

test("computeRequiredRoles maps serviceusage.services.get to roles/serviceusage.serviceUsageConsumer", () => {
  assert.deepEqual(computeRequiredRoles(["serviceusage.services.get"]), [
    "roles/serviceusage.serviceUsageConsumer",
  ]);
  assert.deepEqual(
    computeRequiredRoles([
      "serviceusage.services.get",
      "firebaserules.rulesets.create",
      "datastore.databases.getMetadata",
      "datastore.indexes.create",
    ]),
    [
      "roles/serviceusage.serviceUsageConsumer",
      "roles/firebaserules.admin",
      "roles/datastore.viewer",
      "roles/datastore.indexAdmin",
    ]
  );
});

test("validateServiceAccountJson rejects wrong project_id without leaking key", () => {
  const raw = makeSaJson({ projectId: "wrong-project" });
  assert.throws(() => validateServiceAccountJson(raw, EXPECTED_PROJECT_ID, "FIREBASE_SERVICE_ACCOUNT_JSON"), (err) => {
    assert.match(err.message, /wrong-project/);
    assert.doesNotMatch(err.message, /PRIVATE KEY/);
    return true;
  });
});

test("mergeLeastPrivilegeBindings preserves existing bindings and etag", () => {
  const policy = {
    version: 3,
    etag: "abc123==",
    bindings: [
      { role: "roles/owner", members: ["user:owner@example.com"] },
      { role: "roles/serviceusage.serviceUsageConsumer", members: ["serviceAccount:other@example.com"] },
    ],
  };
  const { policy: updated, addedRoles } = mergeLeastPrivilegeBindings(
    policy,
    "serviceAccount:deploy@example.com",
    ["roles/serviceusage.serviceUsageConsumer", "roles/firebaserules.admin"]
  );
  assert.equal(updated.etag, "abc123==");
  assert.deepEqual(addedRoles, ["roles/serviceusage.serviceUsageConsumer", "roles/firebaserules.admin"]);
  assert.deepEqual(updated.bindings[0].members, ["user:owner@example.com"]);
  assert.deepEqual(updated.bindings[1].members, [
    "serviceAccount:other@example.com",
    "serviceAccount:deploy@example.com",
  ]);
  assert.deepEqual(updated.bindings[2], {
    role: "roles/firebaserules.admin",
    members: ["serviceAccount:deploy@example.com"],
  });
});

test("runPreflight passes immediately when all required permissions are present", async () => {
  const logger = makeLogger();
  const calls = [];
  const fetchImpl = async (url, init) => {
    calls.push({ url: String(url), method: init?.method });
    if (String(url).includes("oauth2.googleapis.com")) {
      return jsonResponse({ access_token: "fake-secret-token-never-log" });
    }
    if (String(url).endsWith(":testIamPermissions")) {
      return jsonResponse({ permissions: REQUIRED_PERMISSIONS });
    }
    throw new Error(`Unexpected URL: ${url}`);
  };

  const result = await runPreflight({
    deploySaRaw: makeSaJson(),
    fetchImpl,
    logger,
    sleepImpl: async () => {},
  });

  assert.equal(result.status, "ok");
  assert.equal(calls.some((c) => c.url.includes("setIamPolicy")), false);
  const output = logger.lines.join("\n");
  assert.doesNotMatch(output, /fake-secret-token-never-log|PRIVATE KEY|deployer@lifereset-e709f/);
});

test("runPreflight fails closed with exact missing permissions when no IAM admin authority exists", async () => {
  const logger = makeLogger();
  const fetchImpl = async (url) => {
    if (String(url).includes("oauth2.googleapis.com")) {
      return jsonResponse({ access_token: "deploy-token-secret" });
    }
    if (String(url).endsWith(":testIamPermissions")) {
      return jsonResponse({
        permissions: REQUIRED_PERMISSIONS.filter((p) => p !== "serviceusage.services.get" && p !== "serviceusage.services.use"),
      });
    }
    throw new Error(`Unexpected URL: ${url}`);
  };

  const result = await runPreflight({
    deploySaRaw: makeSaJson(),
    fetchImpl,
    logger,
    sleepImpl: async () => {},
  });

  assert.equal(result.status, "missing_permissions");
  assert.deepEqual(result.missingPermissions, ["serviceusage.services.get", "serviceusage.services.use"]);
  assert.deepEqual(result.rolesToAdd, ["roles/serviceusage.serviceUsageConsumer"]);
  const output = logger.lines.join("\n");
  assert.match(output, /serviceusage\.services\.get/);
  assert.match(output, /roles\/serviceusage\.serviceUsageConsumer/);
  assert.doesNotMatch(output, /deploy-token-secret|PRIVATE KEY|deployer@lifereset-e709f/);
});

test("runPreflight auto-grants least-privilege role only when GCP_IAM_ADMIN_SA_JSON has setIamPolicy", async () => {
  const logger = makeLogger();
  let setPolicyBody = null;
  let deployChecks = 0;

  const fetchImpl = async (url, init) => {
    const u = String(url);
    if (u.includes("oauth2.googleapis.com")) {
      const assertion = new URLSearchParams(init.body).get("assertion");
      const payload = JSON.parse(Buffer.from(assertion.split(".")[1], "base64url").toString("utf8"));
      return jsonResponse({
        access_token: payload.iss.startsWith("iam-admin@") ? "admin-token-secret" : "deploy-token-secret",
      });
    }
    if (u.endsWith(":testIamPermissions")) {
      const auth = init.headers.Authorization;
      if (auth === "Bearer admin-token-secret") {
        return jsonResponse({ permissions: IAM_ADMIN_PERMISSIONS });
      }
      deployChecks += 1;
      if (deployChecks === 1) {
        return jsonResponse({
          permissions: REQUIRED_PERMISSIONS.filter((p) => p !== "serviceusage.services.get"),
        });
      }
      return jsonResponse({ permissions: REQUIRED_PERMISSIONS });
    }
    if (u.endsWith(":getIamPolicy")) {
      assert.equal(init.headers.Authorization, "Bearer admin-token-secret");
      return jsonResponse({
        version: 3,
        etag: "etag-42",
        bindings: [{ role: "roles/firebaserules.admin", members: ["serviceAccount:deployer@lifereset-e709f.iam.gserviceaccount.com"] }],
      });
    }
    if (u.endsWith(":setIamPolicy")) {
      assert.equal(init.headers.Authorization, "Bearer admin-token-secret");
      setPolicyBody = JSON.parse(init.body);
      return jsonResponse(setPolicyBody.policy);
    }
    throw new Error(`Unexpected URL: ${u}`);
  };

  const result = await runPreflight({
    deploySaRaw: makeSaJson(),
    adminSaRaw: makeSaJson({ email: "iam-admin@lifereset-e709f.iam.gserviceaccount.com" }),
    autoGrant: true,
    fetchImpl,
    logger,
    sleepImpl: async () => {},
  });

  assert.equal(result.status, "granted_and_verified");
  assert.deepEqual(result.addedRoles, ["roles/serviceusage.serviceUsageConsumer"]);
  assert.equal(setPolicyBody.policy.etag, "etag-42");
  assert.ok(
    setPolicyBody.policy.bindings.some(
      (b) =>
        b.role === "roles/serviceusage.serviceUsageConsumer" &&
        b.members.includes("serviceAccount:deployer@lifereset-e709f.iam.gserviceaccount.com")
    )
  );
  const output = logger.lines.join("\n");
  assert.doesNotMatch(output, /admin-token-secret|deploy-token-secret|PRIVATE KEY|deployer@lifereset-e709f|iam-admin@/);
});

test("runPreflight with autoGrant=false reports IAM authority accurately and never calls getIamPolicy or setIamPolicy", async () => {
  const logger = makeLogger();
  const calls = [];
  const fetchImpl = async (url) => {
    calls.push(String(url));
    if (String(url).includes("oauth2.googleapis.com")) {
      return jsonResponse({ access_token: "deploy-token-secret" });
    }
    if (String(url).endsWith(":testIamPermissions")) {
      return jsonResponse({
        permissions: REQUIRED_PERMISSIONS.filter((p) => p !== "serviceusage.services.get"),
      });
    }
    throw new Error(`Unexpected mutation/call URL: ${url}`);
  };

  const result = await runPreflight({
    deploySaRaw: makeSaJson(),
    autoGrant: false,
    checkOnly: true,
    fetchImpl,
    logger,
    sleepImpl: async () => {},
  });

  assert.equal(result.status, "check_only_missing_permissions");
  assert.equal(result.deployCanManageIam, false);
  assert.equal(result.canAutoGrantIam, false);
  assert.equal(calls.some((u) => u.includes("getIamPolicy") || u.includes("setIamPolicy")), false);
  const output = logger.lines.join("\n");
  assert.match(output, /Automated IAM role assignment possible with current credentials: NO/);
  assert.doesNotMatch(output, /deploy-token-secret|PRIVATE KEY|deployer@lifereset-e709f/);
});

test("runPreflight fails closed when datastore.indexes permissions are missing and never auto-grants by default", async () => {
  const logger = makeLogger();
  const calls = [];
  const indexPerms = [
    "datastore.indexes.list",
    "datastore.indexes.get",
    "datastore.indexes.create",
    "datastore.indexes.update",
    "datastore.indexes.delete",
  ];
  const fetchImpl = async (url, init) => {
    const u = String(url);
    calls.push(u);
    if (u.includes("oauth2.googleapis.com")) {
      const assertion = new URLSearchParams(init.body).get("assertion");
      const payload = JSON.parse(Buffer.from(assertion.split(".")[1], "base64url").toString("utf8"));
      return jsonResponse({
        access_token: payload.iss.startsWith("iam-admin@") ? "admin-token-secret" : "deploy-token-secret",
      });
    }
    if (u.endsWith(":testIamPermissions")) {
      if (init.headers.Authorization === "Bearer admin-token-secret") {
        return jsonResponse({ permissions: IAM_ADMIN_PERMISSIONS });
      }
      return jsonResponse({
        permissions: REQUIRED_PERMISSIONS.filter((p) => !indexPerms.includes(p)),
      });
    }
    throw new Error(`Unexpected mutation URL when autoGrant defaults to false: ${u}`);
  };

  // Even when an authorized admin SA is supplied, default autoGrant=false must NOT grant IAM roles.
  const result = await runPreflight({
    deploySaRaw: makeSaJson(),
    adminSaRaw: makeSaJson({ email: "iam-admin@lifereset-e709f.iam.gserviceaccount.com" }),
    fetchImpl,
    logger,
    sleepImpl: async () => {},
  });

  assert.equal(result.status, "missing_permissions");
  assert.deepEqual(result.missingPermissions, indexPerms);
  assert.deepEqual(result.rolesToAdd, ["roles/datastore.indexAdmin"]);
  assert.equal(result.canAutoGrantIam, true);
  assert.equal(calls.some((u) => u.includes("getIamPolicy") || u.includes("setIamPolicy")), false);
  const output = logger.lines.join("\n");
  assert.match(output, /AUTO_GRANT_IAM is disabled \(default\)/);
  assert.match(output, /roles\/datastore\.indexAdmin/);
  assert.doesNotMatch(output, /admin-token-secret|deploy-token-secret|PRIVATE KEY|deployer@lifereset-e709f|iam-admin@/);
});

test("runPreflight passes when all rules and datastore.indexes permissions are present and checklist lists all 4 roles", async () => {
  const fs = await import("node:fs");
  const path = await import("node:path");
  const logger = makeLogger();
  const fetchImpl = async (url) => {
    if (String(url).includes("oauth2.googleapis.com")) {
      return jsonResponse({ access_token: "deploy-token-secret" });
    }
    if (String(url).endsWith(":testIamPermissions")) {
      return jsonResponse({ permissions: REQUIRED_PERMISSIONS });
    }
    throw new Error(`Unexpected URL: ${url}`);
  };

  const result = await runPreflight({
    deploySaRaw: makeSaJson(),
    fetchImpl,
    logger,
    sleepImpl: async () => {},
  });
  assert.equal(result.status, "ok");
  assert.deepEqual(result.missingPermissions, []);
  for (const p of [
    "datastore.indexes.list",
    "datastore.indexes.get",
    "datastore.indexes.create",
    "datastore.indexes.update",
    "datastore.indexes.delete",
  ]) {
    assert.ok(REQUIRED_PERMISSIONS.includes(p), `Missing ${p} in REQUIRED_PERMISSIONS`);
  }

  const checklistPath = path.resolve(path.dirname(new URL(import.meta.url).pathname), "../../docs/PRODUCTION_DEPLOY_CHECKLIST.md");
  const checklist = fs.readFileSync(checklistPath, "utf8");
  for (const role of [
    "roles/serviceusage.serviceUsageConsumer",
    "roles/firebaserules.admin",
    "roles/datastore.viewer",
    "roles/datastore.indexAdmin",
  ]) {
    assert.ok(checklist.includes(role), `Checklist missing ${role}`);
  }
  assert.ok(checklist.includes("AUTO_GRANT_IAM"));
});

test("runPreflight grants roles/datastore.indexAdmin only when autoGrant=true is explicitly passed", async () => {
  const logger = makeLogger();
  let setPolicyBody = null;
  let deployChecks = 0;

  const fetchImpl = async (url, init) => {
    const u = String(url);
    if (u.includes("oauth2.googleapis.com")) {
      const assertion = new URLSearchParams(init.body).get("assertion");
      const payload = JSON.parse(Buffer.from(assertion.split(".")[1], "base64url").toString("utf8"));
      return jsonResponse({
        access_token: payload.iss.startsWith("iam-admin@") ? "admin-token-secret" : "deploy-token-secret",
      });
    }
    if (u.endsWith(":testIamPermissions")) {
      if (init.headers.Authorization === "Bearer admin-token-secret") {
        return jsonResponse({ permissions: IAM_ADMIN_PERMISSIONS });
      }
      deployChecks += 1;
      if (deployChecks === 1) {
        return jsonResponse({
          permissions: REQUIRED_PERMISSIONS.filter((p) => p !== "datastore.indexes.create"),
        });
      }
      return jsonResponse({ permissions: REQUIRED_PERMISSIONS });
    }
    if (u.endsWith(":getIamPolicy")) {
      return jsonResponse({ version: 3, etag: "etag-idx", bindings: [] });
    }
    if (u.endsWith(":setIamPolicy")) {
      setPolicyBody = JSON.parse(init.body);
      return jsonResponse(setPolicyBody.policy);
    }
    throw new Error(`Unexpected URL: ${u}`);
  };

  const result = await runPreflight({
    deploySaRaw: makeSaJson(),
    adminSaRaw: makeSaJson({ email: "iam-admin@lifereset-e709f.iam.gserviceaccount.com" }),
    autoGrant: true,
    fetchImpl,
    logger,
    sleepImpl: async () => {},
  });

  assert.equal(result.status, "granted_and_verified");
  assert.deepEqual(result.addedRoles, ["roles/datastore.indexAdmin"]);
  assert.ok(
    setPolicyBody.policy.bindings.some(
      (b) =>
        b.role === "roles/datastore.indexAdmin" &&
        b.members.includes("serviceAccount:deployer@lifereset-e709f.iam.gserviceaccount.com")
    )
  );
});

