import crypto from "node:crypto";
import fs from "node:fs";

export const EXPECTED_PROJECT_ID = "lifereset-e709f";

// Exact permissions verified for:
//   firebase deploy --only firestore:rules,firestore:indexes --project lifereset-e709f --non-interactive
// on named database ai-studio-android-bcparena-88d38fd4-6367-42fe-8cde-0dc154b6ac64.
export const REQUIRED_PERMISSIONS = [
  // lib/ensureApiEnabled.js -> GET serviceusage.googleapis.com/v1/projects/{project}/services/firestore.googleapis.com
  // Missing serviceusage.services.get produces:
  //   "HTTP Error 403: Permission denied to get service [firestore.googleapis.com]"
  "serviceusage.services.get",
  "serviceusage.services.use", // x-goog-user-project quota header sent by ensureApiEnabled.js
  // lib/rulesDeploy.js -> management/projects.js -> GET cloudresourcemanager.googleapis.com/v1/projects/{project}
  // Needed because this project uses a named Firestore database (not "(default)").
  "resourcemanager.projects.get",
  // lib/deploy/firestore/prepare.js -> FirestoreApi.getDatabase() -> projects.databases.get
  "datastore.databases.getMetadata",
  // lib/deploy/firestore/deploy.js -> composite index management (firestore.indexes.json)
  "datastore.indexes.list",
  "datastore.indexes.get",
  "datastore.indexes.create",
  "datastore.indexes.update",
  "datastore.indexes.delete",
  // lib/rulesDeploy.js -> gcp/rules.js
  "firebaserules.releases.get",
  "firebaserules.releases.list",
  "firebaserules.releases.create",
  "firebaserules.releases.update",
  "firebaserules.rulesets.create",
  "firebaserules.rulesets.get",
  "firebaserules.rulesets.list",
  "firebaserules.rulesets.test",
];

export const IAM_ADMIN_PERMISSIONS = [
  "resourcemanager.projects.getIamPolicy",
  "resourcemanager.projects.setIamPolicy",
];

export const ROLE_PERMISSION_GROUPS = [
  {
    role: "roles/serviceusage.serviceUsageConsumer",
    permissions: ["serviceusage.services.get", "serviceusage.services.use"],
    reason: "Allows firebase-tools to check firestore.googleapis.com status and bill API quota to the project.",
  },
  {
    role: "roles/firebaserules.admin",
    permissions: [
      "resourcemanager.projects.get",
      "firebaserules.releases.get",
      "firebaserules.releases.list",
      "firebaserules.releases.create",
      "firebaserules.releases.update",
      "firebaserules.rulesets.create",
      "firebaserules.rulesets.get",
      "firebaserules.rulesets.list",
      "firebaserules.rulesets.test",
    ],
    reason: "Allows validating, uploading, and releasing firestore.rules and resolving the project number.",
  },
  {
    role: "roles/datastore.viewer",
    permissions: ["datastore.databases.getMetadata"],
    reason: "Allows firebase-tools to verify the named Firestore database exists (projects.databases.get).",
  },
  {
    role: "roles/datastore.indexAdmin",
    permissions: [
      "datastore.indexes.list",
      "datastore.indexes.get",
      "datastore.indexes.create",
      "datastore.indexes.update",
      "datastore.indexes.delete",
    ],
    reason: "Allows firebase-tools to list, inspect, create, update, and remove composite indexes from firestore.indexes.json.",
  },
];

export function computeRequiredRoles(missingPermissions) {
  const missingSet = new Set(missingPermissions);
  return ROLE_PERMISSION_GROUPS
    .filter((group) => group.permissions.some((p) => missingSet.has(p)))
    .map((group) => group.role);
}

export function validateServiceAccountJson(raw, expectedProjectId, label) {
  if (typeof raw !== "string" || !raw.trim()) {
    throw new Error(`${label} is missing or empty.`);
  }
  let parsed;
  try {
    parsed = JSON.parse(raw);
  } catch (err) {
    throw new Error(`${label} is not valid JSON (${err?.name || "SyntaxError"}).`);
  }
  for (const key of ["project_id", "client_email", "private_key"]) {
    if (typeof parsed?.[key] !== "string" || !parsed[key].trim()) {
      throw new Error(`${label} is missing required field '${key}'.`);
    }
  }
  if (parsed.project_id.trim() !== expectedProjectId) {
    throw new Error(
      `${label} targets project '${parsed.project_id.trim()}', expected '${expectedProjectId}'. Stopping safely.`
    );
  }
  return {
    project_id: parsed.project_id.trim(),
    client_email: parsed.client_email.trim(),
    private_key: parsed.private_key,
    token_uri:
      typeof parsed.token_uri === "string" && parsed.token_uri.startsWith("https://")
        ? parsed.token_uri
        : "https://oauth2.googleapis.com/token",
  };
}

function base64Url(input) {
  return Buffer.from(input)
    .toString("base64")
    .replace(/\+/g, "-")
    .replace(/\//g, "_")
    .replace(/=+$/g, "");
}

export function signJwtAssertion(sa, scope = "https://www.googleapis.com/auth/cloud-platform") {
  const now = Math.floor(Date.now() / 1000);
  const header = base64Url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const payload = base64Url(
    JSON.stringify({
      iss: sa.client_email,
      scope,
      aud: sa.token_uri,
      iat: now,
      exp: now + 3600,
    })
  );
  const unsigned = `${header}.${payload}`;
  const signer = crypto.createSign("RSA-SHA256");
  signer.update(unsigned);
  signer.end();
  const signature = signer
    .sign(sa.private_key)
    .toString("base64")
    .replace(/\+/g, "-")
    .replace(/\//g, "_")
    .replace(/=+$/g, "");
  return `${unsigned}.${signature}`;
}

export async function mintAccessToken(sa, fetchImpl = fetch) {
  const assertion = signJwtAssertion(sa);
  const body = new URLSearchParams({
    grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
    assertion,
  });
  const res = await fetchImpl(sa.token_uri, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: body.toString(),
  });
  if (!res.ok) {
    throw new Error(`OAuth token exchange failed with HTTP ${res.status}.`);
  }
  const data = await res.json();
  if (typeof data?.access_token !== "string" || !data.access_token) {
    throw new Error("OAuth token response did not include an access_token.");
  }
  return data.access_token;
}

export async function testIamPermissions(projectId, token, permissions, fetchImpl = fetch) {
  const url = `https://cloudresourcemanager.googleapis.com/v1/projects/${encodeURIComponent(projectId)}:testIamPermissions`;
  const res = await fetchImpl(url, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${token}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ permissions }),
  });
  if (!res.ok) {
    const status = res.status;
    return { ok: false, status, granted: [] };
  }
  const data = await res.json();
  const granted = Array.isArray(data?.permissions) ? data.permissions : [];
  return { ok: true, status: res.status, granted };
}

export function mergeLeastPrivilegeBindings(policy, member, rolesToAdd) {
  const bindings = Array.isArray(policy?.bindings)
    ? policy.bindings.map((b) => ({
        ...b,
        members: Array.isArray(b.members) ? [...b.members] : [],
      }))
    : [];

  const addedRoles = [];
  for (const role of rolesToAdd) {
    const existingUnconditional = bindings.find((b) => b.role === role && !b.condition);
    if (existingUnconditional) {
      if (!existingUnconditional.members.includes(member)) {
        existingUnconditional.members.push(member);
        addedRoles.push(role);
      }
    } else {
      bindings.push({ role, members: [member] });
      addedRoles.push(role);
    }
  }

  return {
    policy: {
      ...policy,
      bindings,
    },
    addedRoles,
  };
}

export async function grantMissingRoles(projectId, adminToken, deploySaEmail, rolesToAdd, fetchImpl = fetch) {
  const baseUrl = `https://cloudresourcemanager.googleapis.com/v1/projects/${encodeURIComponent(projectId)}`;
  const getRes = await fetchImpl(`${baseUrl}:getIamPolicy`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${adminToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ options: { requestedPolicyVersion: 3 } }),
  });
  if (!getRes.ok) {
    throw new Error(`getIamPolicy failed with HTTP ${getRes.status}.`);
  }
  const currentPolicy = await getRes.json();
  const member = `serviceAccount:${deploySaEmail}`;
  const { policy: updatedPolicy, addedRoles } = mergeLeastPrivilegeBindings(currentPolicy, member, rolesToAdd);

  if (addedRoles.length === 0) {
    return { addedRoles: [] };
  }

  const setRes = await fetchImpl(`${baseUrl}:setIamPolicy`, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${adminToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ policy: updatedPolicy }),
  });
  if (!setRes.ok) {
    throw new Error(`setIamPolicy failed with HTTP ${setRes.status}.`);
  }
  return { addedRoles };
}

function logManualRemediation(projectId, missingPermissions, rolesToAdd, logger) {
  logger.error("Firebase Rules & Indexes deployment IAM preflight FAILED (fail-closed).");
  logger.error(`Project: ${projectId}`);
  logger.error(`Missing IAM permission(s): ${missingPermissions.join(", ")}`);
  logger.error(`Required least-privilege role(s): ${rolesToAdd.join(", ")}`);
  logger.error("");
  logger.error("Automated IAM update was NOT possible because no credential with");
  logger.error("'resourcemanager.projects.getIamPolicy' and 'resourcemanager.projects.setIamPolicy' is available.");
  logger.error("A service account cannot grant roles to itself without Project IAM Admin / Owner authority.");
  logger.error("");
  logger.error("Fix (one-time, by a Project Owner / IAM Admin):");
  logger.error("  Option A — Google Cloud Console (works from Android browser):");
  logger.error(`    https://console.cloud.google.com/iam-admin/iam?project=${projectId}`);
  logger.error("    Edit the service account stored in GitHub secret 'FIREBASE_SERVICE_ACCOUNT_JSON' and add:");
  for (const role of rolesToAdd) {
    logger.error(`      - ${role}`);
  }
  logger.error("  Option B — Provide an optional authorized admin secret 'GCP_IAM_ADMIN_SA_JSON'");
  logger.error("    (with roles/resourcemanager.projectIamAdmin) so this workflow grants only those roles automatically.");
  logger.error("  Option C — gcloud CLI (if run from Cloud Shell):");
  for (const role of rolesToAdd) {
    logger.error(
      `    gcloud projects add-iam-policy-binding ${projectId} --member="serviceAccount:<DEPLOY_SA_EMAIL>" --role="${role}"`
    );
  }
}

export async function runPreflight({
  projectId = EXPECTED_PROJECT_ID,
  deploySaRaw,
  adminSaRaw = "",
  autoGrant = false,
  checkOnly = false,
  fetchImpl = fetch,
  sleepImpl = (ms) => new Promise((resolve) => setTimeout(resolve, ms)),
  maxRecheckAttempts = 6,
  logger = console,
}) {
  const deploySa = validateServiceAccountJson(deploySaRaw, projectId, "FIREBASE_SERVICE_ACCOUNT_JSON");
  const deployToken = await mintAccessToken(deploySa, fetchImpl);

  const checkPerms = [...REQUIRED_PERMISSIONS, ...IAM_ADMIN_PERMISSIONS];
  const initialCheck = await testIamPermissions(projectId, deployToken, checkPerms, fetchImpl);

  let missingPermissions;
  let deployCanManageIam = false;

  if (!initialCheck.ok) {
    logger.warn(
      `WARNING: testIamPermissions returned HTTP ${initialCheck.status} for the deploy service account.`
    );
    missingPermissions = [...REQUIRED_PERMISSIONS];
  } else {
    const grantedSet = new Set(initialCheck.granted);
    missingPermissions = REQUIRED_PERMISSIONS.filter((p) => !grantedSet.has(p));
    deployCanManageIam = IAM_ADMIN_PERMISSIONS.every((p) => grantedSet.has(p));
  }

  logger.log(
    `Deploy SA IAM admin authority (getIamPolicy + setIamPolicy): ${deployCanManageIam ? "YES" : "NO"}`
  );

  // Check optional admin credential if present (read-only testIamPermissions).
  let adminToken = null;
  let adminSource = null;
  let adminSecretConfigured = false;
  let adminSecretCanManageIam = false;

  if (deployCanManageIam) {
    adminToken = deployToken;
    adminSource = "FIREBASE_SERVICE_ACCOUNT_JSON";
  }
  if (typeof adminSaRaw === "string" && adminSaRaw.trim()) {
    adminSecretConfigured = true;
    const adminSa = validateServiceAccountJson(adminSaRaw, projectId, "GCP_IAM_ADMIN_SA_JSON");
    const candidateToken = await mintAccessToken(adminSa, fetchImpl);
    const adminCheck = await testIamPermissions(projectId, candidateToken, IAM_ADMIN_PERMISSIONS, fetchImpl);
    adminSecretCanManageIam =
      adminCheck.ok && IAM_ADMIN_PERMISSIONS.every((p) => adminCheck.granted.includes(p));
    logger.log(
      `Optional GCP_IAM_ADMIN_SA_JSON IAM admin authority: ${adminSecretCanManageIam ? "YES" : "NO"}`
    );
    if (!adminToken && adminSecretCanManageIam) {
      adminToken = candidateToken;
      adminSource = "GCP_IAM_ADMIN_SA_JSON";
    }
  } else {
    logger.log("Optional GCP_IAM_ADMIN_SA_JSON configured: NO");
  }

  const baseInfo = {
    deployCanManageIam,
    adminSecretConfigured,
    adminSecretCanManageIam,
    canAutoGrantIam: Boolean(adminToken),
  };

  if (missingPermissions.length === 0) {
    logger.log(
      `IAM preflight OK: deploy service account has all ${REQUIRED_PERMISSIONS.length} required permissions on '${projectId}'.`
    );
    return { status: "ok", addedRoles: [], missingPermissions: [], ...baseInfo };
  }

  const rolesToAdd = computeRequiredRoles(missingPermissions);
  logger.warn(
    `IAM preflight detected ${missingPermissions.length} missing permission(s): ${missingPermissions.join(", ")}`
  );
  logger.warn(`Least-privilege role(s) required: ${rolesToAdd.join(", ")}`);

  if (checkOnly) {
    logger.log(
      `Read-only check complete (no IAM changes made). Automated IAM role assignment possible with current credentials: ${adminToken ? "YES" : "NO"}`
    );
    return {
      status: "check_only_missing_permissions",
      addedRoles: [],
      missingPermissions,
      rolesToAdd,
      ...baseInfo,
    };
  }

  if (!autoGrant) {
    logger.warn("AUTO_GRANT_IAM is disabled (default); refusing to modify IAM permissions automatically.");
    logManualRemediation(projectId, missingPermissions, rolesToAdd, logger);
    return { status: "missing_permissions", addedRoles: [], missingPermissions, rolesToAdd, ...baseInfo };
  }

  if (!adminToken) {
    logManualRemediation(projectId, missingPermissions, rolesToAdd, logger);
    return { status: "missing_permissions", addedRoles: [], missingPermissions, rolesToAdd, ...baseInfo };
  }

  logger.log(`Authorized IAM credential detected (${adminSource}). Applying least-privilege role binding(s)...`);
  const { addedRoles } = await grantMissingRoles(projectId, adminToken, deploySa.client_email, rolesToAdd, fetchImpl);
  if (addedRoles.length > 0) {
    logger.log(`Granted least-privilege role(s): ${addedRoles.join(", ")}`);
  } else {
    logger.log("Requested role bindings were already present; waiting for IAM propagation...");
  }

  // Re-verify permissions after IAM propagation (never assume success blindly).
  let stillMissing = [...missingPermissions];
  for (let attempt = 1; attempt <= maxRecheckAttempts; attempt++) {
    const recheck = await testIamPermissions(projectId, deployToken, REQUIRED_PERMISSIONS, fetchImpl);
    if (recheck.ok) {
      const grantedSet = new Set(recheck.granted);
      stillMissing = REQUIRED_PERMISSIONS.filter((p) => !grantedSet.has(p));
      if (stillMissing.length === 0) {
        logger.log(
          `IAM preflight re-check OK (attempt ${attempt}): all ${REQUIRED_PERMISSIONS.length} permissions active.`
        );
        return { status: "granted_and_verified", addedRoles, missingPermissions: [], ...baseInfo };
      }
    }
    if (attempt < maxRecheckAttempts) {
      await sleepImpl(5000);
    }
  }

  logger.error(
    `ERROR: IAM permissions still missing after grant & propagation wait: ${stillMissing.join(", ")}`
  );
  return { status: "propagation_timeout", addedRoles, missingPermissions: stillMissing, rolesToAdd, ...baseInfo };
}

async function main() {
  const projectId = process.env.FIREBASE_PROJECT_ID?.trim() || EXPECTED_PROJECT_ID;
  const deploySaRaw = process.env.FIREBASE_SERVICE_ACCOUNT_JSON || "";
  const adminSaRaw = process.env.GCP_IAM_ADMIN_SA_JSON || "";
  const autoGrant = process.env.AUTO_GRANT_IAM === "true";
  const checkOnly = process.env.IAM_CHECK_ONLY === "true" || process.env.AUTO_GRANT_IAM === "false";
  const summaryPath = process.env.GITHUB_STEP_SUMMARY || "";

  const result = await runPreflight({ projectId, deploySaRaw, adminSaRaw, autoGrant, checkOnly });

  if (summaryPath) {
    const lines = ["### Firebase Rules & Indexes IAM Authorization Check"];
    lines.push(`- Project: \`${projectId}\``);
    lines.push(`- Mode: \`${checkOnly ? "read_only_check" : autoGrant ? "preflight_with_explicit_auto_grant" : "fail_closed_no_auto_grant"}\``);
    lines.push(`- \`AUTO_GRANT_IAM\`: **${autoGrant ? "ENABLED (explicit)" : "DISABLED (default)"}**`);
    lines.push(`- \`FIREBASE_SERVICE_ACCOUNT_JSON\` can grant IAM roles: **${result.deployCanManageIam ? "YES" : "NO"}**`);
    lines.push(
      `- \`GCP_IAM_ADMIN_SA_JSON\` configured: **${result.adminSecretConfigured ? "YES" : "NO"}**` +
        (result.adminSecretConfigured ? ` (can grant IAM roles: **${result.adminSecretCanManageIam ? "YES" : "NO"}**)` : "")
    );
    lines.push(`- Automated IAM role assignment possible: **${result.canAutoGrantIam ? "YES" : "NO"}**`);
    if (result.status === "ok") {
      lines.push(`- Status: **PASS** (all ${REQUIRED_PERMISSIONS.length} required permissions present).`);
    } else if (result.status === "granted_and_verified") {
      lines.push(
        `- Status: **PASS (Auto-configured)** — granted least-privilege role(s): ${result.addedRoles.map((r) => `\`${r}\``).join(", ")}.`
      );
    } else if (result.status === "check_only_missing_permissions") {
      lines.push("- Status: **READ-ONLY CHECK COMPLETE (No changes made)**");
      lines.push(`- Missing permissions: ${result.missingPermissions.map((p) => `\`${p}\``).join(", ")}`);
      if (result.rolesToAdd?.length) {
        lines.push(`- Required least-privilege roles: ${result.rolesToAdd.map((r) => `\`${r}\``).join(", ")}`);
      }
    } else {
      lines.push("- Status: **BLOCKED (Missing IAM permissions)**");
      lines.push(`- Missing permissions: ${result.missingPermissions.map((p) => `\`${p}\``).join(", ")}`);
      if (result.rolesToAdd?.length) {
        lines.push(`- Required least-privilege roles: ${result.rolesToAdd.map((r) => `\`${r}\``).join(", ")}`);
      }
    }
    fs.appendFileSync(summaryPath, lines.join("\n") + "\n", "utf8");
  }

  if (
    result.status !== "ok" &&
    result.status !== "granted_and_verified" &&
    result.status !== "check_only_missing_permissions"
  ) {
    process.exitCode = 1;
  }
}

const isMain = process.argv[1] && import.meta.url.endsWith(process.argv[1].replace(/\\/g, "/"));
if (isMain) {
  main().catch((err) => {
    console.error(`ERROR: ${err?.message || "Unexpected IAM preflight failure."}`);
    process.exitCode = 1;
  });
}
