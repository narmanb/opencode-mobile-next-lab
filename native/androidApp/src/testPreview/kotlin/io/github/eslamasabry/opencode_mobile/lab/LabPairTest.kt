package io.github.eslamasabry.opencode_mobile.lab

import java.io.File
import java.nio.file.Files
import org.junit.Test

class LabPairTest {
    @Test
    fun `B-LAB-007 pair isolates the starting commit and preserves dirty files`() {
        val root = Files.createTempDirectory("lab-pair").toFile()
        try {
            fun command(script: String): String {
                val p =
                    ProcessBuilder("sh", "-c", script)
                        .directory(root)
                        .redirectErrorStream(true)
                        .start()
                val output = p.inputStream.bufferedReader().readText()
                check(p.waitFor() == 0)
                return output.trim()
            }
            command(
                "git init -q sample && cd sample && echo base > note && git add note && git -c user.name=Lab -c user.email=lab@users.noreply.github.com commit -qm base && echo dirty > note"
            )
            val pair = LabPair("sample", "HEAD", "abc123456789")
            val sha = command(pair.prepare().replace("/root/projects", "."))
            pair.folders.forEach { check(command("git -C $it rev-parse HEAD") == sha) }
            File(root, pair.folders.first() + "/note").writeText("edited")
            check(File(root, pair.folders.last() + "/note").readText().trim() == "base")
            check(File(root, "sample/note").readText().trim() == "dirty")
            check(runCatching { LabPair("../sample", "HEAD", pair.id) }.isFailure)
            check(runCatching { LabPair("sample", "--help", pair.id) }.isFailure)
        } finally {
            root.deleteRecursively()
        }
    }
}
