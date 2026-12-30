#!/usr/bin/env node
/**
 * 上傳 AAB 到 Google Play（預設 internal 內部測試軌道），直接呼叫 Google Play Developer API v3。
 * 環境變數：PLAY_SERVICE_ACCOUNT_JSON（服務帳戶金鑰 JSON 內容）
 * 用法：node scripts/play-upload.mjs <aab> [track] [release-notes]
 */
import { createSign } from "node:crypto";
import { readFileSync } from "node:fs";

const PKG = process.env.PLAY_PACKAGE ?? "com.bananaflow.depthstudio";
const [aab, track = "internal", notesArg = ""] = process.argv.slice(2);
const sa = JSON.parse(process.env.PLAY_SERVICE_ACCOUNT_JSON ?? "{}");
if (!aab || !sa.client_email || !sa.private_key) {
  console.error("用法：node scripts/play-upload.mjs <aab> [track] [notes]，並設定 PLAY_SERVICE_ACCOUNT_JSON");
  process.exit(2);
}
const b64url = (b) => Buffer.from(b).toString("base64url");

async function accessToken() {
  const now = Math.floor(Date.now() / 1000);
  const head = b64url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claim = b64url(
    JSON.stringify({ iss: sa.client_email, scope: "https://www.googleapis.com/auth/androidpublisher", aud: "https://oauth2.googleapis.com/token", iat: now, exp: now + 3600 }),
  );
  const sig = createSign("RSA-SHA256").update(`${head}.${claim}`).sign(sa.private_key, "base64url");
  const r = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion: `${head}.${claim}.${sig}` }),
  });
  const j = await r.json();
  if (!r.ok) throw new Error(`取得授權失敗：${JSON.stringify(j)}`);
  return j.access_token;
}

const token = await accessToken();
const api = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${PKG}`;
async function call(method, url, body, headers = { "content-type": "application/json" }) {
  const r = await fetch(url, { method, headers: { authorization: `Bearer ${token}`, ...headers }, body });
  const text = await r.text();
  const j = text ? JSON.parse(text) : {};
  if (!r.ok) {
    const msg = j.error?.message ?? text;
    throw Object.assign(new Error(`${method} ${url.replace(api, "")} → ${r.status} ${msg}`), { apiMessage: msg });
  }
  return j;
}

const edit = await call("POST", `${api}/edits`, "{}");
const bundle = await call(
  "POST",
  `https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/${PKG}/edits/${edit.id}/bundles?uploadType=media`,
  readFileSync(aab),
  { "content-type": "application/octet-stream" },
);
console.log(`已上傳 AAB，versionCode ${bundle.versionCode}`);
const notes = notesArg.slice(0, 480);
const release = (status) => ({
  track,
  releases: [{ versionCodes: [String(bundle.versionCode)], status, ...(notes ? { releaseNotes: [{ language: "zh-TW", text: notes }] } : {}) }],
});
try {
  await call("PUT", `${api}/edits/${edit.id}/tracks/${track}`, JSON.stringify(release("completed")));
} catch (e) {
  // 尚未發佈過的新 APP（草稿狀態）只能建立 draft 版本
  if (!/draft/i.test(e.apiMessage ?? "")) throw e;
  console.log("APP 仍為草稿狀態，改以 draft 版本建立（需在 Play Console 手動推出）");
  await call("PUT", `${api}/edits/${edit.id}/tracks/${track}`, JSON.stringify(release("draft")));
}
await call("POST", `${api}/edits/${edit.id}:commit`);
console.log(`完成：versionCode ${bundle.versionCode} 已送到 ${track} 軌道`);
