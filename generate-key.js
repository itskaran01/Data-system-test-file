const crypto = require("node:crypto");
const fs = require("node:fs");
const path = require("node:path");

const configPath = path.join(__dirname, "config.json");
const config = JSON.parse(fs.readFileSync(configPath, "utf8"));

const hoursArgIndex = process.argv.indexOf("--hours");
const hours = hoursArgIndex >= 0 ? Number(process.argv[hoursArgIndex + 1]) : 24;

if (!Number.isFinite(hours) || hours <= 0) {
  console.error("Invalid --hours value.");
  process.exit(1);
}

const payload = {
  purpose: "reactivate",
  version: config.appVersion,
  keyId: crypto.randomUUID(),
  issuedAt: Math.floor(Date.now() / 1000),
  expiresAt: Math.floor(Date.now() / 1000) + hours * 3600
};

const body = Buffer.from(JSON.stringify(payload)).toString("base64url");
const signature = crypto
  .createHmac("sha256", config.activationSecret)
  .update(body)
  .digest("hex");

process.stdout.write(`${body}.${signature}\n`);
