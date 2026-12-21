package io.github.eslamasabry.opencode_mobile

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

/** Only wraps the opted-in helper. No shell parsing of argv, settings, or account data. */
internal object LabClaude {
    fun wrap(home: File, argv: List<String>): List<String> {
        if (!Files.isRegularFile(File(home, ".lab-claude-v1").toPath(), NOFOLLOW_LINKS)) return argv
        return listOf("/bin/sh", "-c", script, "lab-claude") + argv
    }

    val script =
        """
        choice="$(head -c 40 "${'$'}HOME/.lab-claude-v1" 2>/dev/null)"
        if [ "$(timeout 5 /home/oc/.local/bin/claude --version 2>/dev/null)" = "2.1.333 (Claude Code)" ]; then
            case "${'$'}choice" in
                Balanced) export CLAUDE_CODE_EFFORT_LEVEL=medium ;;
                Economy) export CLAUDE_CODE_EFFORT_LEVEL=low ;;
                Performance) export CLAUDE_CODE_EFFORT_LEVEL=high ;;
            esac
        fi
        exec "$@"
        """
            .trimIndent()
}
