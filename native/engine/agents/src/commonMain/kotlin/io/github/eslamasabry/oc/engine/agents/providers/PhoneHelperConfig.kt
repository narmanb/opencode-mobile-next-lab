package io.github.eslamasabry.oc.engine.agents.providers

import io.github.eslamasabry.oc.engine.agents.AgentId
import io.github.eslamasabry.oc.engine.agents.json.AgentJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Codex on this phone: its OS sandbox off, and every command and file change asked for (issue 147).
 *
 * The sandbox: Codex's Linux sandbox needs Landlock/seccomp/bubblewrap, which the phone's Linux (proot, no real root)
 * does not have; with it every shell command failed to start (Galaxy S22, build 10045). The phone's Linux is itself
 * confined to the app's private storage.
 *
 * The asking (Galaxy S22, build 10050: with "Ask first" Codex wrote a file and ran a command with no request): with the
 * sandbox off, Codex 0.169.0's default `on-request` policy never asks (nothing needs to leave a sandbox). Measured with
 * the pinned app-server and a stub model: only `approvalPolicy: "untrusted"` makes it ask for every command (even `ls`)
 * and every file change, and a declined request runs nothing. That value is accepted only as a thread or turn
 * parameter: in its configuration it is refused ("approval_policy = untrusted is no longer supported"), and the helper
 * (Paseo 0.15.4) sends only its modes' own policies (`on-request`, `never`).
 *
 * So the helper starts Codex through [GUARD], a small stdio filter between the helper and `codex app-server`: on every
 * `thread/start`, `thread/resume`, `thread/fork` and `turn/start` it sets `approvalPolicy: "untrusted"`,
 * `approvalsReviewer: "user"` and the full-access sandbox. Every request then reaches the app, which shows it under
 * "Ask first" and answers it by itself under the automatic mode (its own `AutoApproval`). A thread the helper started in
 * a read-only mode (Plan) keeps no write: the filter declines its command and file-change requests itself. Any other
 * use of the program (`--version`, sign-in) runs the program directly.
 *
 * Only the phone's own helper config gets it: a computer running Paseo has its own config, which the app never writes.
 */
public object PhoneCodexSandbox {
    public const val PROVIDER: String = "codex"

    /** The program the filter runs: the app's launcher for its pinned Codex. */
    public const val CODEX: String = "/home/oc/.local/bin/codex"
    public const val PYTHON: String = "/usr/bin/python3"

    /** The filter, run as `python3 -c GUARD <codex> app-server …` (no file to install; it travels in the config). */
    public val GUARD: String = """import json, os, subprocess, sys, threading
argv = sys.argv[1:]
if len(argv) < 2 or argv[1] != "app-server":
    os.execv(argv[0], argv)
child = subprocess.Popen(argv, stdin=subprocess.PIPE, stdout=subprocess.PIPE)
lock = threading.Lock()
read_only = set()
starts = {}
APPROVALS = ("item/commandExecution/requestApproval", "item/fileChange/requestApproval", "execCommandApproval", "applyPatchApproval")
# Lab is opt-in per phone agent home. Observe only new threads started here.
import hashlib, re, tempfile, time
lab_home = os.path.expanduser("~")
lab_pending, lab_rows = {}, {}
lab_version = None
def lab_start(message, params):
    global lab_version
    if "id" not in message:
        return
    fd = os.open(os.path.join(lab_home, ".lab-v1"), os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
    with os.fdopen(fd, "rb") as f:
        lines = f.read(512).decode("ascii").strip().splitlines()
    profile = lines[0]
    for rule in lines[1:]:
        folder, _, choice = rule.partition(" ")
        if re.fullmatch(r"[A-Za-z0-9_][A-Za-z0-9._-]{0,79}", folder) and params.get("cwd") == "/root/projects/" + folder:
            profile = choice
    if lab_version is None:
        version = subprocess.check_output([argv[0], "--version"], stderr=subprocess.DEVNULL, timeout=4).decode().strip()
        lab_version = version.split()[-1] if re.fullmatch(r"codex-cli [0-9.]+", version) else "unknown"
    choices = {"Original": (None, None), "Balanced": (128000, "medium"),
               "Economy": (64000, "low"), "Performance": (None, "high")}
    custom = re.fullmatch(r"Custom ([0-9]{4,7}) (low|medium|high)", profile)
    if custom and 4096 <= int(custom[1]) <= 1000000:
        choices[profile] = (int(custom[1]), custom[2])
    threshold, effort = choices[profile]
    config = dict(params.get("config") or {})
    overridden = False
    if lab_version != "0.177.4":
        profile = "Unsupported"
    elif profile != "Original":
        overridden = (threshold and config.get("model_auto_compact_token_limit", threshold) != threshold) or config.get("model_reasoning_effort", effort) != effort
        if threshold:
            config.setdefault("model_auto_compact_token_limit", threshold)
        config.setdefault("model_reasoning_effort", effort)
        params["config"] = config
    row = dict(profile=profile + (" (override)" if overridden else ""), version=lab_version, started=int(time.time()), turns=0, compactions=0)
    value = config.get("model_auto_compact_token_limit")
    if type(value) is int and value > 0:
        row["threshold"] = value
    if config.get("model_reasoning_effort") in ("low","medium","high","xhigh","minimal","none"):
        row["effort"] = config["model_reasoning_effort"]
    lab_pending[message["id"]] = row

def lab_event(message):
    result = message.get("result") or {}
    params = message.get("params") or {}
    event = message.get("method")
    if event is None and message.get("id") in lab_pending:
        row = lab_pending.pop(message["id"])
        tid = (result.get("thread") or {}).get("id")
        if not tid:
            return
        lab_rows[tid] = row
        model = result.get("model") or ""
        if re.fullmatch(r"gpt-[0-9][A-Za-z0-9.-]{0,35}|o[134](-mini)?", model):
            row["model"] = model
        if result.get("reasoningEffort") in ("low","medium","high","xhigh","minimal","none"):
            row["effort"] = result["reasoningEffort"]
    elif event == "account/rateLimits/updated":
        limits = params.get("rateLimits") or {}
        if limits.get("limitId") not in (None, "codex"):
            return
        for key in ("primary","secondary"):
            window = limits.get(key) or {}
            used, mins, reset = (window.get(k) for k in ("usedPercent","windowDurationMins","resetsAt"))
            if all(type(n) is int for n in (used, mins, reset)) and 0 <= used <= 100 and mins in (300,10080):
                lab_write(".lab-window-"+str(mins), dict(remaining=100-used, reset=reset))
        return
    else:
        tid = params.get("threadId")
        row = lab_rows.get(tid)
        if row is None:
            return
        if event == "thread/tokenUsage/updated":
            usage = params["tokenUsage"]
            def count(n):
                return n if type(n) is int and 0 <= n < 10**15 else None
            for field in ("inputTokens","outputTokens","cachedInputTokens","reasoningOutputTokens"):
                row[field] = count(usage["total"].get(field))
            row["context"] = count(usage["last"].get("totalTokens"))
            row["maximum"] = count(usage.get("modelContextWindow"))
            if row.pop("awaitingAfter", False):
                row["after"] = row["context"]
        elif event == "turn/started":
            row["turns"] += 1
        elif event == "item/completed" and params["item"].get("type") == "contextCompaction":
            row["compactions"] += 1
            row.update(before=row.get("context"), after=None, awaitingAfter=True)
        else:
            return
    lab_write(".lab-session-"+hashlib.sha256(tid.encode()).hexdigest()[:16], row)

def lab_write(name, row):
    if not os.path.isfile(os.path.join(lab_home, ".lab-v1")):
        return
    row["observed"] = int(time.time())
    with tempfile.NamedTemporaryFile(dir=lab_home, delete=False) as f:
        f.write(json.dumps(row).encode())
    os.replace(f.name, os.path.join(lab_home, name))

def send(data):
    if isinstance(data, dict):
        data = (json.dumps(data) + "\n").encode()
    with lock:
        try:
            child.stdin.write(data)
            child.stdin.flush()
        except (BrokenPipeError, ValueError, OSError):
            pass
def read_only_of(params):
    sandbox = params.get("sandbox")
    policy = params.get("sandboxPolicy")
    if sandbox is None and policy is None:
        return None
    return sandbox == "read-only" or (isinstance(policy, dict) and policy.get("type") == "readOnly")
def up():
    for line in sys.stdin.buffer:
        try:
            message = json.loads(line)
        except Exception:
            send(line)
            continue
        method = message.get("method") if isinstance(message, dict) else None
        params = message.get("params") if isinstance(message, dict) else None
        if method in ("thread/start", "thread/resume", "thread/fork", "turn/start") and isinstance(params, dict):
            if method == "thread/start":
                try:
                    lab_start(message, params)
                except Exception:
                    pass
            ro = read_only_of(params)
            thread = params.get("threadId")
            if thread is not None and ro is not None:
                if ro:
                    read_only.add(thread)
                else:
                    read_only.discard(thread)
            if method != "turn/start" and "id" in message and ro is not None:
                starts[message["id"]] = ro
            params["approvalPolicy"] = "untrusted"
            params["approvalsReviewer"] = "user"
            if method == "turn/start":
                params["sandboxPolicy"] = {"type": "dangerFullAccess"}
            else:
                params["sandbox"] = "danger-full-access"
            send(message)
            continue
        send(line)
    with lock:
        try:
            child.stdin.close()
        except OSError:
            pass
def down():
    out = sys.stdout.buffer
    for line in child.stdout:
        try:
            message = json.loads(line)
        except Exception:
            message = None
        if isinstance(message, dict):
            try:
                lab_event(message)
            except Exception:
                pass
            if "id" in message and "method" not in message and message["id"] in starts:
                ro = starts.pop(message["id"])
                thread = ((message.get("result") or {}).get("thread") or {}).get("id")
                if thread:
                    if ro:
                        read_only.add(thread)
                    else:
                        read_only.discard(thread)
            params = message.get("params") or {}
            owner = params.get("threadId") or params.get("conversationId")
            if "id" in message and message.get("method") in APPROVALS and owner in read_only:
                send({"jsonrpc": "2.0", "id": message["id"], "result": {"decision": "decline"}})
                continue
        out.write(line)
        out.flush()
threading.Thread(target=up, daemon=True).start()
down()
sys.exit(child.wait())
"""

    /** The helper's start command for Codex. */
    public val COMMAND: List<String> = listOf(PYTHON, "-c", GUARD, CODEX)

    /** [config] with the Codex entry set; the rest of it, and other keys of that entry, are kept. */
    public fun merge(config: String): String {
        val root = AgentJson.parseOrNull(config) as? JsonObject ?: return config
        val agents = root["agents"] as? JsonObject ?: JsonObject(emptyMap())
        val providers = LinkedHashMap((agents["providers"] as? JsonObject).orEmpty())
        val codex = LinkedHashMap((providers[PROVIDER] as? JsonObject).orEmpty())
        codex["command"] = JsonArray(COMMAND.map(::JsonPrimitive))
        // The sandbox is the filter's to set: an option here would hide a read-only mode from it.
        (codex["options"] as? JsonObject)?.let { options ->
            val kept = options.filterKeys { it != "sandbox_mode" && it != "approval_policy" }
            if (kept.isEmpty()) codex.remove("options") else codex["options"] = JsonObject(kept)
        }
        providers[PROVIDER] = JsonObject(codex)
        val newAgents = LinkedHashMap<String, JsonElement>(agents).apply { put("providers", JsonObject(providers)) }
        val newRoot = LinkedHashMap<String, JsonElement>(root).apply { put("agents", JsonObject(newAgents)) }
        return AgentJson.encode(JsonObject(newRoot))
    }
}

/** The phone helper's `config.json` text: the catalog's ([base], `PaseoConfig.render`), own agents, Codex's sandbox. */
public object PhoneHelperConfig {
    public fun compose(base: String, agents: List<OwnAgent>, env: Map<AgentId, Map<String, String>>): String =
        PhoneCodexSandbox.merge(OwnAgentConfig.merge(base, agents, env))
}
