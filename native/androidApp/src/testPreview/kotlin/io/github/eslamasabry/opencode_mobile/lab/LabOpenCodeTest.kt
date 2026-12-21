package io.github.eslamasabry.opencode_mobile.lab

import io.github.eslamasabry.opencode_mobile.LabOpenCode
import java.nio.file.Files
import org.junit.Test

class LabOpenCodeTest {
    @Test
    fun `B-LAB-009 allow only pinned compaction choices`() {
        val root = Files.createTempDirectory("lab-server").toFile()
        try {
            val file = root.resolve(LabOpenCode.FILE)
            val cli = root.resolve("opencode2")
            fun config(choice: String, version: String = "2.5.1"): String {
                file.writeText(choice)
                cli.writeText("#!/bin/sh\necho opencode v$version\n")
                check(cli.setExecutable(true))
                val script =
                    "set -eu\nunset OPENCODE_CONFIG_CONTENT\n" +
                        LabOpenCode.launch.replace("/root/", root.path + "/") +
                        "printenv OPENCODE_CONFIG_CONTENT || true"
                val pb = ProcessBuilder("sh", "-c", script)
                pb.environment()["PATH"] = root.path + ":" + System.getenv("PATH")
                val process = pb.start()
                val value = process.inputStream.bufferedReader().readText().trim()
                check(process.waitFor() == 0)
                return value
            }
            check("15000" in config("Balanced"))
            check("10000" in config("Economy"))
            check("30000" in config("Performance"))
            check("\"auto\":false" in config("Manual"))
            check(config("Balanced", "1.0").isEmpty())
            check(config("unknown").isEmpty())
        } finally {
            root.deleteRecursively()
        }
    }
}
