import base64
import hashlib
import hmac
import json
import os
import time
import tkinter as tk
from pathlib import Path
from tkinter import messagebox


APP_DIR = Path(__file__).resolve().parent
STATE_PATH = APP_DIR / "state.json"
SECRET_PATH = APP_DIR / "secret.key"
APP_VERSION = "1.0.0"
USAGE_LIMIT_SECONDS = 3600


def load_secret() -> bytes:
    if SECRET_PATH.exists():
        return SECRET_PATH.read_bytes().strip()

    secret = base64.urlsafe_b64encode(os.urandom(32))
    SECRET_PATH.write_bytes(secret)
    return secret


SECRET = load_secret()


def sign_payload(payload: dict) -> str:
    body = json.dumps(payload, separators=(",", ":"), sort_keys=True).encode("utf-8")
    body_b64 = base64.urlsafe_b64encode(body).decode("ascii")
    signature = hmac.new(SECRET, body_b64.encode("ascii"), hashlib.sha256).hexdigest()
    return f"{body_b64}.{signature}"


def verify_token(token: str) -> dict:
    try:
        body_b64, signature = token.strip().split(".", 1)
    except ValueError as exc:
        raise ValueError("Key format is invalid.") from exc

    expected = hmac.new(SECRET, body_b64.encode("ascii"), hashlib.sha256).hexdigest()
    if not hmac.compare_digest(signature, expected):
        raise ValueError("Key signature is invalid.")

    try:
        payload = json.loads(base64.urlsafe_b64decode(body_b64.encode("ascii")))
    except Exception as exc:
        raise ValueError("Key payload could not be decoded.") from exc

    if payload.get("purpose") != "reactivate":
        raise ValueError("Key purpose is not supported.")

    if payload.get("version") != APP_VERSION:
        raise ValueError("Key version does not match this build.")

    expires_at = payload.get("expires_at")
    if expires_at and time.time() > expires_at:
        raise ValueError("Key has expired.")

    return payload


def default_state() -> dict:
    return {
        "mobile_data_enabled": False,
        "usage_seconds": 0,
        "expired": False,
        "session_started_at": None,
        "last_activation_key_id": None,
    }


def load_state() -> dict:
    if not STATE_PATH.exists():
        return default_state()

    try:
        with STATE_PATH.open("r", encoding="utf-8") as handle:
            data = json.load(handle)
    except Exception:
        return default_state()

    state = default_state()
    state.update(data)
    return state


def save_state(state: dict) -> None:
    with STATE_PATH.open("w", encoding="utf-8") as handle:
        json.dump(state, handle, indent=2)


class GuardedApp:
    def __init__(self, root: tk.Tk) -> None:
        self.root = root
        self.root.title("Mobile Data Guarded App")
        self.root.geometry("600x420")

        self.state = load_state()
        self.running = False
        self.timer_job = None
        self.last_tick = None

        self.mobile_var = tk.BooleanVar(value=self.state["mobile_data_enabled"])

        self.status_var = tk.StringVar()
        self.usage_var = tk.StringVar()
        self.expiry_var = tk.StringVar()

        self.activation_entry = None
        self.start_button = None
        self.stop_button = None

        self.build_ui()
        self.refresh_labels()
        self.refresh_controls()

    def build_ui(self) -> None:
        frame = tk.Frame(self.root, padx=18, pady=18)
        frame.pack(fill="both", expand=True)

        title = tk.Label(
            frame,
            text="Mobile Data Only Runtime",
            font=("Segoe UI", 18, "bold"),
        )
        title.pack(anchor="w")

        subtitle = tk.Label(
            frame,
            text=(
                "This prototype only runs when mobile data mode is enabled. "
                "After 1 hour of active use it locks itself and must be reactivated "
                "with an encrypted activation key."
            ),
            justify="left",
            wraplength=560,
        )
        subtitle.pack(anchor="w", pady=(8, 16))

        network_frame = tk.LabelFrame(frame, text="Network Guard", padx=12, pady=12)
        network_frame.pack(fill="x", pady=(0, 12))

        mobile_check = tk.Checkbutton(
            network_frame,
            text="Simulate Mobile Data Enabled",
            variable=self.mobile_var,
            command=self.on_mobile_toggle,
        )
        mobile_check.pack(anchor="w")

        info = tk.Label(
            network_frame,
            text="For a desktop prototype, mobile data is simulated with this switch.",
            fg="#555555",
        )
        info.pack(anchor="w", pady=(6, 0))

        usage_frame = tk.LabelFrame(frame, text="Usage Control", padx=12, pady=12)
        usage_frame.pack(fill="x", pady=(0, 12))

        tk.Label(usage_frame, textvariable=self.status_var, font=("Segoe UI", 11, "bold")).pack(anchor="w")
        tk.Label(usage_frame, textvariable=self.usage_var).pack(anchor="w", pady=(6, 0))
        tk.Label(usage_frame, textvariable=self.expiry_var).pack(anchor="w", pady=(4, 0))

        button_row = tk.Frame(usage_frame)
        button_row.pack(anchor="w", pady=(12, 0))

        self.start_button = tk.Button(button_row, text="Start Using App", width=18, command=self.start_session)
        self.start_button.pack(side="left")

        self.stop_button = tk.Button(button_row, text="Stop Session", width=18, command=self.stop_session)
        self.stop_button.pack(side="left", padx=(8, 0))

        key_frame = tk.LabelFrame(frame, text="Activation Key", padx=12, pady=12)
        key_frame.pack(fill="both", expand=True)

        instructions = tk.Label(
            key_frame,
            text=(
                "After expiry, generate a key with generate_key.py and paste it here to reactivate the app."
            ),
            justify="left",
            wraplength=560,
        )
        instructions.pack(anchor="w")

        self.activation_entry = tk.Text(key_frame, height=5, wrap="word")
        self.activation_entry.pack(fill="both", expand=True, pady=(10, 10))

        action_row = tk.Frame(key_frame)
        action_row.pack(anchor="w")

        tk.Button(action_row, text="Activate App", command=self.activate_from_key).pack(side="left")
        tk.Button(action_row, text="Clear Key Box", command=self.clear_key_box).pack(side="left", padx=(8, 0))

        self.root.protocol("WM_DELETE_WINDOW", self.on_close)

    def on_mobile_toggle(self) -> None:
        self.state["mobile_data_enabled"] = self.mobile_var.get()
        save_state(self.state)
        self.refresh_controls()

    def start_session(self) -> None:
        if self.state["expired"]:
            messagebox.showerror("Expired", "This build is locked. Activate it with a valid key first.")
            return

        if not self.state["mobile_data_enabled"]:
            messagebox.showwarning("Mobile Data Required", "Enable mobile data mode before starting the app.")
            return

        if self.running:
            return

        self.running = True
        self.last_tick = time.time()
        self.state["session_started_at"] = self.last_tick
        save_state(self.state)
        self.tick()
        self.refresh_controls()

    def stop_session(self) -> None:
        if not self.running:
            return

        self.running = False
        self.state["session_started_at"] = None
        save_state(self.state)

        if self.timer_job is not None:
            self.root.after_cancel(self.timer_job)
            self.timer_job = None

        self.refresh_controls()

    def tick(self) -> None:
        if not self.running:
            return

        now = time.time()
        elapsed = int(now - self.last_tick)
        if elapsed > 0:
            self.state["usage_seconds"] += elapsed
            self.last_tick = now
            save_state(self.state)

        if self.state["usage_seconds"] >= USAGE_LIMIT_SECONDS:
            self.enforce_expiry()
            return

        self.refresh_labels()
        self.timer_job = self.root.after(1000, self.tick)

    def enforce_expiry(self) -> None:
        self.running = False
        self.state["expired"] = True
        self.state["session_started_at"] = None
        self.state["mobile_data_enabled"] = False
        self.mobile_var.set(False)

        # Simulate erasing local app data while preserving the lock marker.
        self.state["usage_seconds"] = USAGE_LIMIT_SECONDS
        save_state(self.state)

        if self.timer_job is not None:
            self.root.after_cancel(self.timer_job)
            self.timer_job = None

        self.refresh_controls()
        messagebox.showerror(
            "App Locked",
            "The app exceeded 1 hour of use and has been locked. Enter a new activation key to use it again.",
        )

    def activate_from_key(self) -> None:
        token = self.activation_entry.get("1.0", "end").strip()
        if not token:
            messagebox.showwarning("Missing Key", "Paste an activation key first.")
            return

        try:
            payload = verify_token(token)
        except ValueError as exc:
            messagebox.showerror("Invalid Key", str(exc))
            return

        self.state = default_state()
        self.state["last_activation_key_id"] = payload.get("key_id")
        save_state(self.state)
        self.mobile_var.set(False)
        self.clear_key_box()
        self.refresh_controls()
        messagebox.showinfo("Activated", "The app has been reactivated. Enable mobile data mode to use it again.")

    def clear_key_box(self) -> None:
        self.activation_entry.delete("1.0", "end")

    def refresh_labels(self) -> None:
        used = self.state["usage_seconds"]
        remaining = max(0, USAGE_LIMIT_SECONDS - used)
        self.usage_var.set(
            f"Used: {used // 60} min {used % 60} sec | Remaining: {remaining // 60} min {remaining % 60} sec"
        )

        if self.state["expired"]:
            self.status_var.set("Status: Locked")
            self.expiry_var.set("The app must be reactivated with an encrypted key.")
        elif self.running:
            self.status_var.set("Status: Running on mobile data")
            self.expiry_var.set("Active session is counting toward the 1-hour limit.")
        else:
            self.status_var.set("Status: Ready")
            self.expiry_var.set("Start a session only after mobile data mode is enabled.")

    def refresh_controls(self) -> None:
        self.refresh_labels()
        expired = self.state["expired"]
        mobile_enabled = self.state["mobile_data_enabled"]

        self.start_button.config(state="normal" if (not expired and mobile_enabled and not self.running) else "disabled")
        self.stop_button.config(state="normal" if self.running else "disabled")

    def on_close(self) -> None:
        self.stop_session()
        self.root.destroy()


if __name__ == "__main__":
    root = tk.Tk()
    app = GuardedApp(root)
    root.mainloop()
