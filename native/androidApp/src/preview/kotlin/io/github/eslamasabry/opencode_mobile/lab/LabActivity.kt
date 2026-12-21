package io.github.eslamasabry.opencode_mobile.lab

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.*
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.*
import java.nio.file.StandardOpenOption.READ
import java.util.Date
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

/** Android launcher shortcut. No account identifiers or arbitrary text in the trial store. */
class LabActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("lab-trials-v1", MODE_PRIVATE) }
    private lateinit var page: LinearLayout
    private val profiles =
        listOf(
            "Original",
            "Balanced",
            "Economy",
            "Performance",
            "Custom",
            "Custom 128000 medium",
            "Custom 64000 medium",
            "Custom 128000 high",
        )
    private val providers = listOf("Codex", "Claude", "OpenCode", "OpenRouter")
    private val windows = listOf(300, 10080)
    private var days = 7
    private var providerFilter = "All"
    private var profileFilter = "All"
    private var export = ""
    private var visible = false

    override fun onStart() {
        super.onStart()
        visible = true
    }

    override fun onStop() {
        visible = false
        super.onStop()
    }

    private fun now() = System.currentTimeMillis() / 1000

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    private fun notice(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun <T : View> add(view: T): T {
        page.addView(view, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        return view
    }

    private fun text(s: String, size: Int = 16) =
        add(
            TextView(this).apply {
                text = s
                textSize = size.toFloat()
                setTextColor(if (size >= 20) 0xff79e5ca.toInt() else 0xffe3ebf2.toInt())
                setPadding(0, dp(6), 0, dp(4))
            }
        )

    private fun action(label: String, block: () -> Unit) =
        add(
            Button(this).apply {
                text = label
                isAllCaps = false
                minHeight = dp(48)
                setOnClickListener { block() }
            }
        )

    private fun menu(choices: List<String>) =
        add(
            Spinner(this).apply {
                adapter =
                    ArrayAdapter(
                        this@LabActivity,
                        android.R.layout.simple_spinner_dropdown_item,
                        choices,
                    )
                minimumHeight = dp(48)
            }
        )

    private fun number(label: String) =
        add(
            EditText(this).apply {
                hint = label
                inputType = InputType.TYPE_CLASS_NUMBER
                minHeight = dp(48)
            }
        )

    private fun runIo(block: () -> Unit) {
        worker.execute {
            try {
                block()
            } catch (_: Exception) {
                runOnUiThread {
                    notice("Could not read or save Lab data. Check storage and try again.")
                }
            }
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        render()
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }

    private fun render() {
        page =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(20), dp(36), dp(20), dp(48))
            }
        setContentView(
            ScrollView(this).apply {
                setBackgroundColor(0xff101820.toInt())
                fitsSystemWindows = true
                addView(page)
            }
        )
        text("OpenCode Lab", 30)
        run {
            text("Phone Codex", 21)
            text(
                "Choose an agent home for new chats. Original Default leaves your config intact. Tracking stays local. Other agents and resumed chats are unchanged."
            )
            val target = page
            runIo {
                val homes = File(filesDir.canonicalFile, "linux/ubuntu/home/oc/.oc-profiles")
                val list =
                    if (
                        homes.canonicalFile ==
                            File(filesDir.canonicalFile, "linux/ubuntu/home/oc/.oc-profiles")
                    )
                        homes
                            .listFiles()
                            .orEmpty()
                            .filter {
                                it.name.matches(Regex("[A-Za-z0-9_-]{1,80}")) &&
                                    Files.isDirectory(it.toPath(), NOFOLLOW_LINKS)
                            }
                            .sortedBy { it.name }
                    else emptyList()
                runOnUiThread {
                    if (page === target && !isDestroyed) {
                        if (list.isEmpty()) text("Set up a phone agent first, then reopen Lab.")
                        list.forEachIndexed { i, home ->
                            action("Agent home ${i+1} · ${home.name.take(10)}") { homePage(home) }
                        }
                        action("OpenCode 2 · compaction settings") { serverPage() }
                        dashboard()
                    }
                }
            }
        }
    }

    private fun serverPage() {
        val root = File(filesDir.canonicalFile, "linux/ubuntu/root")
        runIo {
            if (!root.isDirectory || root.canonicalFile != root.absoluteFile) {
                runOnUiThread { notice("Set up the phone Linux environment first.") }
                return@runIo
            }
            val file = File(root, io.github.eslamasabry.opencode_mobile.LabOpenCode.FILE)
            val supported = listOf("Balanced", "Economy", "Performance", "Manual")
            val choice = read(file)?.takeIf { it in supported }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                page.removeAllViews()
                action("Back to comparisons") { render() }
                text("OpenCode 2", 24)
                text("Saved for next server start · ${choice ?: "Original or unavailable"}")
                text(
                    "Phone server 2.5.1 only. Restart the phone server when ready. These settings request recent tokens to retain at automatic compaction. Model context and reasoning stay unchanged. Other versions ignore the overlay. The server does not confirm activation here."
                )
                fun select(value: String?) = runIo {
                    require(root.canonicalFile == root.absoluteFile)
                    if (value == null) Files.deleteIfExists(file.toPath())
                    else {
                        val tmp = File.createTempFile("lab", null, root)
                        tmp.writeText(value)
                        Files.move(tmp.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
                    }
                    runOnUiThread { if (!isDestroyed) serverPage() }
                }
                action("Balanced · retain 15K") { select("Balanced") }
                action("Economy · retain 10K · background off") { select("Economy") }
                action("Performance · retain 30K") { select("Performance") }
                text(
                    "Manual turns off automatic and background compaction. Compact your chat before the model fills up."
                )
                action("Manual only") { select("Manual") }
                action("Restore Original Default") { select(null) }
                (page.parent as ScrollView).scrollTo(0, 0)
            }
        }
    }

    private fun read(f: File): String? {
        val path = f.toPath()
        if (!Files.isRegularFile(path, NOFOLLOW_LINKS)) return null
        return Files.newInputStream(path, READ, NOFOLLOW_LINKS).use { stream ->
            val buf = ByteArray(2048)
            val count = stream.read(buf)
            if (count in 1..2047) String(buf, 0, count, Charsets.UTF_8) else null
        }
    }

    private fun validProfile(value: String) =
        value in profiles.take(4) || value.matches(Regex("Custom [0-9]{4,7} (low|medium|high)"))

    private fun reports(home: File): Pair<List<String>, List<String>> {
        require(home.canonicalFile == home.absoluteFile)
        val files = home.listFiles().orEmpty()
        val sessions =
            files
                .filter { it.name.matches(Regex("[.]lab-session-[0-9a-f]{16}")) }
                .sortedByDescending { it.lastModified() }
                .take(20)
                .mapNotNull { file ->
                    try {
                        read(file)?.let { summarize(JSONObject(it)) }
                    } catch (_: Exception) {
                        "Unreadable session report"
                    }
                }
        val quotas = windows.mapNotNull { minutes ->
            try {
                read(File(home, ".lab-window-$minutes"))?.let {
                    val q = JSONObject(it)
                    val left = q.getLong("reset") - now()
                    val reset =
                        if (left <= 0) "expired" else "resets in ${left/3600}h ${left/60%60}m"
                    val warning =
                        if (left > 0 && q.getInt("remaining") <= 10) "Low allowance · " else ""
                    "$warning$minutes min · ${q.getInt("remaining")}% left · $reset\nObserved ${Date(q.getLong("observed")*1000)}"
                }
            } catch (_: Exception) {
                "Unreadable quota report"
            }
        }
        return sessions to quotas
    }

    private fun homePage(home: File) {
        runIo {
            require(home.canonicalFile == home.absoluteFile)
            val selected = read(File(home, ".lab-v1"))
            val claude = read(File(home, ".lab-claude-v1"))?.takeIf { it in profiles.take(4) }
            val (sessions, quotas) = reports(home)
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                page.removeAllViews()
                action("Back to comparisons") { render() }
                text("Codex · ${home.name.take(10)}", 22)
                val lines = selected?.lines().orEmpty()
                text(
                    "Selected for new chats · ${lines.firstOrNull()?.takeIf { validProfile(it) } ?: "Off or unreadable"}"
                )
                lines
                    .drop(1)
                    .filter {
                        it.matches(Regex("[A-Za-z0-9_][A-Za-z0-9._-]{0,79} .*")) &&
                            validProfile(it.substringAfter(' '))
                    }
                    .forEach { text(it) }
                text(
                    "Codex 0.177.4 only. Targets trigger automatic compaction. Model limits still apply. Retained tokens, background summaries and hard caps are unavailable here. Explicit chat settings win."
                )
                fun save(value: String?, name: String = ".lab-v1") = runIo {
                    require(home.canonicalFile == home.absoluteFile)
                    val file = File(home, name).toPath()
                    if (value == null) Files.deleteIfExists(file)
                    else {
                        val tmp = File.createTempFile("lab", null, home)
                        tmp.writeText(value)
                        Files.move(tmp.toPath(), file, ATOMIC_MOVE, REPLACE_EXISTING)
                    }
                    runOnUiThread { if (!isDestroyed) homePage(home) }
                }
                action("Balanced · 128K · medium (suggested)") { save("Balanced") }
                action("Economy · 64K · low") { save("Economy") }
                action("Performance · model default · high") { save("Performance") }
                action("Original Default · track only") { save("Original") }
                val limit = number("Custom threshold · 4096 to 1000000")
                val effort = menu(listOf("medium", "low", "high"))
                action("Use custom profile") {
                    val n = limit.text.toString().toIntOrNull()
                    if (n == null || n !in 4096..1000000) notice("Enter a valid threshold.")
                    else save("Custom $n ${effort.selectedItem}")
                }
                val exchange =
                    add(
                        EditText(this).apply {
                            hint = "Paste a custom profile · Custom 90000 medium"
                            isSingleLine = true
                            inputType =
                                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                        }
                    )
                action("Import into controls") {
                    val value = exchange.text.toString().trim()
                    val parts = value.split(' ')
                    if (
                        !validProfile(value) ||
                            parts.size != 3 ||
                            parts[1].toInt() !in 4096..1000000
                    )
                        notice("Use Custom followed by a threshold and low, medium or high.")
                    else {
                        limit.setText(parts[1])
                        effort.setSelection(listOf("medium", "low", "high").indexOf(parts[2]))
                        notice("Review and tap Use custom profile to save.")
                    }
                }
                action("Export custom settings to clipboard") {
                    val n = limit.text.toString().toIntOrNull()
                    if (n == null || n !in 4096..1000000) notice("Enter a valid threshold.")
                    else {
                        getSystemService(android.content.ClipboardManager::class.java)
                            ?.setPrimaryClip(
                                android.content.ClipData.newPlainText(
                                    "Lab profile",
                                    "Custom $n ${effort.selectedItem}",
                                )
                            )
                    }
                }
                action("Restore defaults and stop tracking") { save(null) }
                text("Claude Code · ${claude ?: "Original or unavailable"}", 21)
                text(
                    "For supported models on 2.1.333 only. Restart the agent helper and start a new chat. The environment forces effort over chat settings. Activation is unconfirmed. Context and quota stay separate."
                )
                val claudeChoice =
                    menu(listOf("Balanced · medium", "Economy · low", "Performance · high"))
                action("Set Claude effort for this home") {
                    save(
                        claudeChoice.selectedItem.toString().substringBefore(' '),
                        ".lab-claude-v1",
                    )
                }
                action("Restore Claude defaults") { save(null, ".lab-claude-v1") }
                text("Codex project override", 21)
                val folder =
                    add(
                        EditText(this).apply {
                            hint = "Folder directly under /root/projects"
                            isSingleLine = true
                        }
                    )
                val projectChoice = menu(profiles.filter { it != "Custom" })
                action("Replace project overrides") {
                    val name = folder.text.toString()
                    if (!name.matches(Regex("[A-Za-z0-9_][A-Za-z0-9._-]{0,79}")))
                        notice("Use a simple folder name.")
                    else {
                        val base = lines.firstOrNull()?.takeIf { validProfile(it) } ?: "Original"
                        save("$base\n$name ${projectChoice.selectedItem}")
                    }
                }
                text("Compare two worktrees", 21)
                text(
                    "Use a trusted Git project directly under /root/projects. Lab creates two branches at one commit. Uncommitted files stay in the original. Selecting a home profile above clears project overrides."
                )
                val project =
                    add(
                        EditText(this).apply {
                            hint = "Project folder name"
                            isSingleLine = true
                        }
                    )
                val revision =
                    add(
                        EditText(this).apply {
                            hint = "Commit hash or HEAD"
                            isSingleLine = true
                        }
                    )
                val mode =
                    menu(
                        listOf(
                            "Context · 128K vs 64K at medium",
                            "Reasoning · medium vs high at 128K",
                            "Original vs Balanced",
                        )
                    )
                val reverse =
                    add(CheckBox(this).apply { text = "Reverse order for a repeat trial" })
                action("Prepare a pair") {
                    val repo = project.text.toString()
                    val ref = revision.text.toString().ifEmpty { "HEAD" }
                    if (
                        !repo.matches(Regex("[A-Za-z0-9_][A-Za-z0-9._-]{0,79}")) ||
                            !(ref == "HEAD" || ref.matches(Regex("[A-Fa-f0-9]{7,64}")))
                    ) {
                        notice("Choose a folder name and a valid Git commit.")
                        return@action
                    }
                    val pair =
                        LabPair(
                            repo,
                            ref,
                            java.util.UUID.randomUUID().toString().replace("-", "").take(12),
                        )
                    val choices =
                        when (mode.selectedItemPosition) {
                            0 -> listOf("Custom 128000 medium", "Custom 64000 medium")
                            1 -> listOf("Custom 128000 medium", "Custom 128000 high")
                            else -> listOf("Original", "Balanced")
                        }.let { if (reverse.isChecked) it.reversed() else it }
                    AlertDialog.Builder(this)
                        .setTitle("Create two working copies?")
                        .setMessage(
                            "This uses disk space and replaces existing project overrides in this home. No prompt will be sent. Running both tasks yourself may consume roughly two tasks of allowance. No automatic merge."
                        )
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Create") { _, _ ->
                            runIo {
                                val result =
                                    io.github.eslamasabry.opencode_mobile.BuiltinLinux.get(
                                            application
                                        )
                                        .run(pair.prepare(), 90, logOutput = false)
                                val sha = result.output.trim().lineSequence().last()
                                if (
                                    result.exitCode != 0 || !sha.matches(Regex("[a-f0-9]{40,64}"))
                                ) {
                                    runOnUiThread {
                                        notice(
                                            "Git could not confirm both copies. Check the project, commit, storage and any lab-${pair.id} branches."
                                        )
                                    }
                                } else {
                                    val base =
                                        selected?.lineSequence()?.firstOrNull()?.takeIf {
                                            validProfile(it)
                                        } ?: "Original"
                                    val overrides =
                                        pair.folders.zip(choices).joinToString("\n") {
                                            "${it.first} ${it.second}"
                                        }
                                    runOnUiThread {
                                        if (!isDestroyed) {
                                            notice(
                                                "Created at ${sha.take(12)}. Check the saved overrides below."
                                            )
                                            save("$base\n$overrides")
                                        }
                                    }
                                }
                            }
                        }
                        .show()
                }
                text(
                    "Start a new phone Codex chat in each folder in order. Use identical instructions and model. Leave explicit effort unset. Check reports after starting. Measure each task separately above, then review changes in Git and keep the preferred branch."
                )
                text("Latest reports", 22)
                text("Refreshes every 10 seconds while open.")
                val quotaText =
                    text(quotas.joinToString("\n").ifEmpty { "No reported Codex allowance." })
                text(
                    "Context uses the last reported token total as an estimate. Cache and reasoning are subsets. Turns are user turns, not API requests. — means unavailable."
                )
                val sessionText =
                    text(sessions.joinToString("\n\n").ifEmpty { "No tracked chats yet." })
                fun refresh() {
                    sessionText.postDelayed(
                        {
                            if (!isDestroyed && sessionText.parent === page) {
                                if (visible)
                                    runIo {
                                        val (current, limits) = reports(home)
                                        runOnUiThread {
                                            sessionText.text =
                                                current.joinToString("\n\n").ifEmpty {
                                                    "No tracked chats yet."
                                                }
                                            quotaText.text =
                                                limits.joinToString("\n").ifEmpty {
                                                    "No reported Codex allowance."
                                                }
                                        }
                                    }
                                refresh()
                            }
                        },
                        10000,
                    )
                }
                refresh()
                action("Delete session and quota reports") {
                    confirm {
                        runIo {
                            require(home.canonicalFile == home.absoluteFile)
                            home
                                .listFiles()
                                .orEmpty()
                                .filter {
                                    it.name.matches(
                                        Regex("[.]lab-(session-[0-9a-f]{16}|window-(300|10080))")
                                    )
                                }
                                .forEach { Files.deleteIfExists(it.toPath()) }
                            runOnUiThread { if (!isDestroyed) homePage(home) }
                        }
                    }
                }
                (page.parent as ScrollView).scrollTo(0, 0)
            }
        }
    }

    private fun summarize(row: JSONObject): String {
        fun v(key: String) = if (row.isNull(key)) "—" else row.optString(key)
        val context = row.optLong("context", -1)
        val max = row.optLong("maximum", -1)
        val percent = if (max > 0 && context >= 0) " · ${100*context/max}%" else ""
        val boundary = listOf(max, row.optLong("threshold", -1)).filter { it > 0 }.minOrNull()
        val alert = if (boundary != null && context >= boundary * 0.9) "Near limit · " else ""
        return "${v("profile")} · Codex ${v("version")} · ${v("model")} · ${v("effort")}\n" +
            "${Date(row.getLong("observed")*1000)} · ${row.getLong("observed")-row.getLong("started")}s observed\n" +
            "${alert}~${v("context")} / ${v("maximum")}$percent · trigger ${v("threshold")}\n" +
            "In ${v("inputTokens")} · cached ${v("cachedInputTokens")}\nOut ${v("outputTokens")} · reasoning ${v("reasoningOutputTokens")}\n" +
            "${v("turns")} turns · ${v("compactions")} compactions\nLast surrounding estimates · ${v("before")} → ${v("after")}"
    }

    private fun confirm(block: () -> Unit) {
        AlertDialog.Builder(this)
            .setMessage("Delete these local measurements permanently?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ -> block() }
            .show()
    }

    private fun rows(): List<Trial> {
        val data = JSONArray(prefs.getString("rows", "[]"))
        return (0 until data.length()).map {
            val r = data.getJSONArray(it)
            Trial(
                r.getString(0),
                r.getInt(1),
                r.getString(2),
                r.getLong(3),
                r.getLong(4),
                r.optInt(5, -1).takeIf { it >= 0 },
                r.optInt(6, -1).takeIf { it >= 0 },
                r.optLong(7, -1).takeIf { it >= 0 },
                r.optLong(8, -1).takeIf { it >= 0 },
                r.getBoolean(9),
                r.getBoolean(10),
                r.optInt(11, -1).takeIf { it >= 0 },
                r.optLong(13, -1).takeIf { it > 0 },
                r.optString(14, "Unknown"),
                r.optString(15, "Unknown"),
            )
        }
    }

    private fun dashboard() {
        text("Task comparisons", 23)
        text(
            "Manual readings · last $days days. Percentage points per successful task include failed attempts. Whole percentages can hide about one point of change. Unmatched work cannot establish savings."
        )
        val all = rows()
        val recent = all.filter {
            it.end >= now() - 86400L * days &&
                (providerFilter == "All" || it.provider == providerFilter) &&
                (profileFilter == "All" || it.profile == profileFilter)
        }
        action("Filter · $providerFilter / $profileFilter") {
            val choices = listOf("All") + providers
            AlertDialog.Builder(this)
                .setTitle("Provider")
                .setItems(choices.toTypedArray()) { _, i ->
                    val variants = listOf("All") + profiles
                    AlertDialog.Builder(this)
                        .setTitle("Profile")
                        .setItems(variants.toTypedArray()) { _, j ->
                            providerFilter = choices[i]
                            profileFilter = variants[j]
                            render()
                        }
                        .show()
                }
                .show()
        }
        text(compareTrials(recent))
        action("Change period · 1, 7 or 30 days") {
            days =
                when (days) {
                    1 -> 7
                    7 -> 30
                    else -> 1
                }
            render()
        }
        val pending = prefs.getString("pending", null)
        if (pending == null) {
            text("Start a measurement", 20)
            text(
                "Use one account per provider. Record the actual profile and remaining allowance just before work. This timer never launches paid work."
            )
            val provider = menu(providers)
            val window = menu(listOf("Five hours", "Weekly"))
            val profile = menu(profiles)
            val before = number("Remaining %")
            val reset = number("Minutes until reset")
            action("Start timer") {
                val value = before.text.toString().toIntOrNull()
                val mins = reset.text.toString().toIntOrNull()
                val length = windows[window.selectedItemPosition]
                if (value == null || value !in 0..100 || mins == null || mins !in 1..length) {
                    notice("Enter 0–100% and a reset within the selected window.")
                } else {
                    val start = now()
                    val item =
                        JSONArray(
                            listOf(
                                provider.selectedItem,
                                length,
                                profile.selectedItem,
                                start,
                                value,
                                start + mins * 60,
                            )
                        )
                    prefs.edit().putString("pending", item.toString()).apply()
                    render()
                }
            }
        } else {
            val p = JSONArray(pending)
            text("${p.getString(0)} · ${p.getInt(1)} min · ${p.getString(2)}", 20)
            text(
                "Started ${Date(p.getLong(3)*1000)} with ${p.getInt(4)}% left. Expected reset near ${Date(p.getLong(5)*1000)}."
            )
            val after = number("Remaining % now · optional")
            val rating = number("Quality 1–5 · optional")
            val active = number("Active seconds · optional")
            val build = menu(listOf("Build unknown", "Build passed", "Build failed"))
            val tests = menu(listOf("Tests unknown", "Tests passed", "Tests failed"))
            val success = add(CheckBox(this).apply { text = "Task succeeded" })
            val reliable =
                add(
                    CheckBox(this).apply {
                        text = "Same reset and account, updated reading, no outside usage"
                    }
                )
            action("Record outcome") {
                val value = after.text.toString().toIntOrNull()
                val score = rating.text.toString().toIntOrNull()
                val seconds = active.text.toString().toLongOrNull()
                if (
                    active.text.isNotEmpty() &&
                        (seconds == null || seconds !in 1..(now() - p.getLong(3)))
                )
                    notice("Active time must fit the elapsed time.")
                else if (
                    (after.text.isNotEmpty() && (value == null || value !in 0..100)) ||
                        (rating.text.isNotEmpty() && (score == null || score !in 1..5))
                )
                    notice("Check the percentage and rating.")
                else {
                    val trial =
                        Trial(
                            p.getString(0),
                            p.getInt(1),
                            p.getString(2),
                            p.getLong(3),
                            now(),
                            p.getInt(4),
                            value,
                            p.getLong(5),
                            if (reliable.isChecked) p.getLong(5) else null,
                            !reliable.isChecked,
                            success.isChecked,
                            score,
                            seconds,
                            build.selectedItem.toString(),
                            tests.selectedItem.toString(),
                        )
                    val data = JSONArray()
                    (all + trial).forEach { data.put(JSONArray(it.cells())) }
                    prefs.edit().remove("pending").putString("rows", data.toString()).apply()
                    render()
                }
            }
            action("Discard timer") {
                prefs.edit().remove("pending").apply()
                render()
            }
        }
        text("History", 21)
        text(
            recent
                .takeLast(20)
                .reversed()
                .joinToString("\n\n") {
                    "${Date(it.end*1000)} · ${it.provider} · ${it.minutes} min\n${it.profile} · ${if(it.success) "Success" else "Failed"} · ${it.rating ?: "—"}/5\n${it.build} · ${it.tests} · ${it.end-it.start}s elapsed\n" +
                        "${it.before}% → ${it.after ?: "—"}% · ${it.problem ?: "${it.points} pp"}"
                }
                .ifEmpty { "No saved tasks in this period." }
        )
        action("Export tasks · CSV") {
            saveFile(
                "csv",
                (listOf(Trial.headers) + recent.map { it.cells() }).joinToString("\n") { row ->
                    row.joinToString(",") { it?.toString().orEmpty() }
                },
            )
        }
        action("Export tasks · JSON") {
            val data = JSONArray()
            recent.forEach { data.put(JSONObject(Trial.headers.zip(it.cells()).toMap())) }
            saveFile("json", data.toString(2))
        }
        text("Project instructions", 20)
        text("Preview and copy a short block for AGENTS.md or CLAUDE.md. Your files stay unchanged until you merge it in the project editor.")
        action("Preview project guidance") {
            val guidance =
                "Prioritize correctness and verify the result. Search first and read targeted sections. " +
                "Reuse unchanged context unless a check is needed. Keep diagnostics concise and preserve errors. " +
                "Before starting a fresh session, update PROJECT_STATE.md with decisions, changed files, " +
                "tests, open risks and the next step. Leave out credentials and private data."
            AlertDialog.Builder(this)
                .setTitle("Project guidance")
                .setMessage(guidance)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Copy") { _, _ ->
                    getSystemService(android.content.ClipboardManager::class.java)
                        ?.setPrimaryClip(android.content.ClipData.newPlainText("Project guidance", guidance))
                }
                .show()
        }
        action("Delete all manual measurements") {
            confirm {
                prefs.edit().clear().apply()
                render()
            }
        }
    }

    private fun saveFile(ext: String, value: String) {
        export = value
        startActivityForResult(
            Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = if (ext == "csv") "text/csv" else "application/json"
                putExtra(Intent.EXTRA_TITLE, "lab-tasks.$ext")
            },
            41,
        )
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 41 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val value = export
        if (value.isEmpty()) {
            notice("Please export again.")
            return
        }
        runIo {
            requireNotNull(contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use {
                it.write(value)
            }
            runOnUiThread { notice("Saved task measurements.") }
        }
    }
}
