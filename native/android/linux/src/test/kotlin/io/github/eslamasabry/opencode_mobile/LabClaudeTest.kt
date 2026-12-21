package io.github.eslamasabry.opencode_mobile.lab

import io.github.eslamasabry.opencode_mobile.LabClaude
import java.nio.file.Files
import org.junit.Test

class LabClaudeTest {
    @Test
    fun `B-LAB-011 Claude effort gated by version and home`() {
        val home = Files.createTempDirectory("lab-agent").toFile()
        try {
            val argv = listOf("/bin/sh", "-c", "printenv CLAUDE_CODE_EFFORT_LEVEL || true")
            check(LabClaude.wrap(home, argv) == argv)
            fun checkChoice(choice: String, version: String): String {
                home.resolve(".lab-claude-v1").writeText(choice)
                val cli = home.resolve("claude")
                cli.writeText("#!/bin/sh\necho '$version (Claude Code)'\n")
                check(cli.setExecutable(true))
                val pb =
                    ProcessBuilder(
                        LabClaude.wrap(home, argv).map {
                            it.replace("/home/oc/.local/bin/claude", cli.path)
                        }
                    )
                pb.environment()["HOME"] = home.path
                pb.environment().remove("CLAUDE_CODE_EFFORT_LEVEL")
                val p = pb.start()
                val value = p.inputStream.bufferedReader().readText().trim()
                check(p.waitFor() == 0)
                return value
            }
            check(checkChoice("Balanced", "2.1.333") == "medium")
            check(checkChoice("Economy", "2.1.333") == "low")
            check(checkChoice("Performance", "2.1.333") == "high")
            check(checkChoice("Performance", "1.0").isEmpty())
        } finally {
            home.deleteRecursively()
        }
    }
}
