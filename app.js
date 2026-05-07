const fallbackConfig = {
  appName: "SignalLock",
  appVersion: "2.0.0",
  usageLimitSeconds: 3600,
  activationSecret: "replace-this-for-production",
  stateStorageKey: "signal-lock-mobile-state",
  onboarding: {
    title: "Mobile-only access for controlled sessions",
    copy:
      "SignalLock is designed for sensitive workflows where access should only happen on mobile data and only for a limited, trackable time window.",
    steps: [
      "Enable mobile data mode to satisfy the network guard.",
      "Start a monitored session when the user is ready.",
      "After one hour of active use, the build locks itself.",
      "Paste a signed activation key to reactivate the app."
    ]
  }
};

const config = await loadConfig();
const storageKey = config.stateStorageKey;

const refs = {
  appRoot: document.getElementById("appRoot"),
  settingsToggle: document.getElementById("settingsToggle"),
  settingsSheet: document.getElementById("settingsSheet"),
  closeSettings: document.getElementById("closeSettings"),
  mobileToggle: document.getElementById("mobileToggle"),
  activationKey: document.getElementById("activationKey"),
  activateBtn: document.getElementById("activateBtn"),
  clearBtn: document.getElementById("clearBtn"),
  message: document.getElementById("message"),
  onboardingTemplate: document.getElementById("onboardingTemplate"),
  dashboardTemplate: document.getElementById("dashboardTemplate"),
  lockedTemplate: document.getElementById("lockedTemplate")
};

const defaultState = () => ({
  hasSeenOnboarding: false,
  mobileDataEnabled: false,
  usageSeconds: 0,
  expired: false,
  running: false,
  lastActivationKeyId: null,
  screen: "onboarding"
});

const appState = loadState();
let timerId = null;
let lastTick = null;

hydrate();

function hydrate() {
  syncInitialScreen();
  bindGlobalEvents();
  render();
  restoreRunningSession();
}

async function loadConfig() {
  try {
    const response = await fetch("./config.json");
    if (!response.ok) {
      throw new Error("config load failed");
    }
    const remoteConfig = await response.json();
    return {
      ...fallbackConfig,
      ...remoteConfig,
      onboarding: {
        ...fallbackConfig.onboarding,
        ...(remoteConfig.onboarding || {})
      }
    };
  } catch {
    return fallbackConfig;
  }
}

function loadState() {
  try {
    const raw = localStorage.getItem(storageKey);
    if (!raw) {
      return defaultState();
    }
    return { ...defaultState(), ...JSON.parse(raw) };
  } catch {
    return defaultState();
  }
}

function saveState() {
  localStorage.setItem(storageKey, JSON.stringify(appState));
}

function syncInitialScreen() {
  if (appState.expired) {
    appState.screen = "locked";
    return;
  }

  if (appState.hasSeenOnboarding) {
    appState.screen = "dashboard";
  }
}

function bindGlobalEvents() {
  refs.settingsToggle.addEventListener("click", openSettings);
  refs.closeSettings.addEventListener("click", closeSettings);
  refs.settingsSheet.addEventListener("click", (event) => {
    if (event.target === refs.settingsSheet) {
      closeSettings();
    }
  });

  refs.mobileToggle.addEventListener("change", () => {
    appState.mobileDataEnabled = refs.mobileToggle.checked;
    saveState();
    render();
  });

  refs.activateBtn.addEventListener("click", activateFromKey);
  refs.clearBtn.addEventListener("click", () => {
    refs.activationKey.value = "";
    setMessage("");
  });

  document.addEventListener("visibilitychange", () => {
    if (document.hidden && appState.running) {
      stopSession({ quiet: true });
      setMessage("Session paused because the app left the active screen.");
    }
  });

  window.addEventListener("beforeunload", () => {
    if (appState.running) {
      stopSession({ quiet: true });
    }
  });
}

function render() {
  refs.mobileToggle.checked = appState.mobileDataEnabled;

  if (appState.screen === "onboarding" && !appState.expired) {
    renderOnboarding();
    return;
  }

  if (appState.expired) {
    renderLocked();
    return;
  }

  renderDashboard();
}

function renderOnboarding() {
  const fragment = refs.onboardingTemplate.content.cloneNode(true);
  fragment.querySelector(".hero-title").textContent = config.onboarding.title;
  fragment.querySelector(".hero-copy").textContent = config.onboarding.copy;

  const stepsRoot = fragment.querySelector("#onboardingSteps");
  config.onboarding.steps.forEach((step, index) => {
    const card = document.createElement("article");
    card.className = "step-card";
    card.innerHTML = `
      <span class="step-index">0${index + 1}</span>
      <p>${step}</p>
    `;
    stepsRoot.appendChild(card);
  });

  refs.appRoot.replaceChildren(fragment);
  document.getElementById("beginSetupBtn").addEventListener("click", () => {
    appState.hasSeenOnboarding = true;
    appState.screen = "dashboard";
    saveState();
    render();
  });
}

function renderDashboard() {
  const fragment = refs.dashboardTemplate.content.cloneNode(true);
  const remaining = Math.max(0, config.usageLimitSeconds - appState.usageSeconds);
  const statusBanner = fragment.querySelector("#statusBanner");
  const statusCopy = fragment.querySelector("#statusCopy");
  const timerRing = fragment.querySelector("#timerRing");
  const progress = Math.max(0, Math.min(100, (remaining / config.usageLimitSeconds) * 100));

  statusBanner.textContent = appState.running
    ? "Session active on mobile data"
    : appState.mobileDataEnabled
      ? "Ready for protected session"
      : "Mobile data required before session start";

  statusBanner.className = `status-banner ${appState.running ? "status-active" : appState.mobileDataEnabled ? "status-ready" : "status-alert"}`;
  statusCopy.textContent = appState.running
    ? "The session is currently consuming active runtime."
    : "Open runtime controls any time to change network mode or paste a new key.";

  fragment.querySelector("#remainingPrimary").textContent = formatCompact(remaining);
  fragment.querySelector("#usedMetric").textContent = formatCompact(appState.usageSeconds);
  fragment.querySelector("#networkMetric").textContent = appState.mobileDataEnabled ? "Cellular" : "Blocked";
  timerRing.style.background = `conic-gradient(from 220deg, var(--accent) 0 ${progress}%, rgba(15, 106, 97, 0.12) ${progress}% 100%)`;

  refs.appRoot.replaceChildren(fragment);

  const startBtn = document.getElementById("startBtn");
  const stopBtn = document.getElementById("stopBtn");
  startBtn.disabled = appState.running || !appState.mobileDataEnabled || appState.expired;
  stopBtn.disabled = !appState.running;

  startBtn.addEventListener("click", startSession);
  stopBtn.addEventListener("click", () => stopSession());
}

function renderLocked() {
  const fragment = refs.lockedTemplate.content.cloneNode(true);
  fragment.querySelector("#lockedUsage").textContent = formatCompact(appState.usageSeconds);
  fragment.querySelector("#lastKeyId").textContent = appState.lastActivationKeyId || "None";
  refs.appRoot.replaceChildren(fragment);
  document.getElementById("unlockCtaBtn").addEventListener("click", openSettings);
}

function openSettings() {
  refs.settingsSheet.classList.remove("hidden");
  refs.settingsSheet.setAttribute("aria-hidden", "false");
}

function closeSettings() {
  refs.settingsSheet.classList.add("hidden");
  refs.settingsSheet.setAttribute("aria-hidden", "true");
}

function startSession() {
  if (appState.expired) {
    appState.screen = "locked";
    render();
    setMessage("This build is locked. Enter a fresh activation key.", true);
    return;
  }

  if (!appState.mobileDataEnabled) {
    setMessage("Enable mobile data mode before starting a session.", true);
    openSettings();
    return;
  }

  if (appState.running) {
    return;
  }

  appState.running = true;
  appState.screen = "dashboard";
  lastTick = Date.now();
  saveState();
  setMessage("Protected session started.");
  render();

  timerId = window.setInterval(() => {
    const now = Date.now();
    const elapsed = Math.floor((now - lastTick) / 1000);
    if (elapsed <= 0) {
      return;
    }

    appState.usageSeconds += elapsed;
    lastTick = now;
    saveState();

    if (appState.usageSeconds >= config.usageLimitSeconds) {
      enforceExpiry();
      return;
    }

    renderDashboard();
  }, 1000);
}

function stopSession(options = {}) {
  appState.running = false;
  saveState();

  if (timerId !== null) {
    clearInterval(timerId);
    timerId = null;
  }

  render();
  if (!options.quiet) {
    setMessage("Session paused.");
  }
}

function enforceExpiry() {
  if (timerId !== null) {
    clearInterval(timerId);
    timerId = null;
  }

  Object.assign(appState, {
    mobileDataEnabled: false,
    usageSeconds: config.usageLimitSeconds,
    expired: true,
    running: false,
    screen: "locked"
  });

  saveState();
  render();
  setMessage("Usage limit reached. A new signed activation key is required.", true);
  openSettings();
}

function restoreRunningSession() {
  if (!appState.running || appState.expired) {
    return;
  }

  appState.running = false;
  saveState();
  setMessage("The previous active session was paused during reload for safety.");
  render();
}

function setMessage(text, isError = false) {
  refs.message.textContent = text;
  refs.message.classList.toggle("message-error", isError);
}

function formatCompact(seconds) {
  const mins = Math.floor(seconds / 60);
  const secs = seconds % 60;
  return `${mins}m ${secs}s`;
}

async function activateFromKey() {
  const token = refs.activationKey.value.trim();
  if (!token) {
    setMessage("Paste an activation key first.", true);
    return;
  }

  try {
    const payload = await verifyToken(token);
    Object.assign(appState, defaultState(), {
      hasSeenOnboarding: true,
      lastActivationKeyId: payload.keyId,
      screen: "dashboard"
    });
    refs.activationKey.value = "";
    saveState();
    render();
    setMessage("Build reactivated. Enable mobile data and begin a new session.");
    closeSettings();
  } catch (error) {
    setMessage(error.message, true);
  }
}

async function verifyToken(token) {
  const parts = token.split(".");
  if (parts.length !== 2) {
    throw new Error("Key format is invalid.");
  }

  const [bodyB64, signature] = parts;
  const expected = await hmacHex(config.activationSecret, bodyB64);
  if (signature !== expected) {
    throw new Error("Key signature is invalid.");
  }

  const payload = JSON.parse(decodeBase64Url(bodyB64));
  if (payload.purpose !== "reactivate") {
    throw new Error("Key purpose is not supported.");
  }
  if (payload.version !== config.appVersion) {
    throw new Error("Key version does not match this build.");
  }
  if (payload.expiresAt && Date.now() / 1000 > payload.expiresAt) {
    throw new Error("Key has expired.");
  }
  return payload;
}

async function hmacHex(secret, text) {
  const encoder = new TextEncoder();
  const key = await crypto.subtle.importKey(
    "raw",
    encoder.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const signatureBuffer = await crypto.subtle.sign("HMAC", key, encoder.encode(text));
  return [...new Uint8Array(signatureBuffer)]
    .map((byte) => byte.toString(16).padStart(2, "0"))
    .join("");
}

function decodeBase64Url(input) {
  const padded = input.replace(/-/g, "+").replace(/_/g, "/");
  return atob(padded);
}
