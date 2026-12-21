package io.github.eslamasabry.opencode_mobile.lab

internal data class LabPair(val repo: String, val revision: String, val id: String) {
    init {
        require(repo.matches(Regex("[A-Za-z0-9_][A-Za-z0-9._-]{0,79}")))
        require(revision == "HEAD" || revision.matches(Regex("[a-fA-F0-9]{7,64}")))
        require(id.matches(Regex("[0-9a-f]{12}")))
    }

    val folders = listOf("lab-$id-a", "lab-$id-b")

    fun prepare(): String =
        """
        set -eu
        cd /root/projects
        test ! -L '$repo'
        test -d '$repo/.git'
        test ! -L '$repo/.git'
        test ! -e '${folders[0]}'
        test ! -e '${folders[1]}'
        cd '$repo'
        commit=${'$'}(git rev-parse --verify --end-of-options '$revision^{commit}')
        git -c core.hooksPath=/dev/null worktree add -q -b '${folders[0]}' '../${folders[0]}' "${'$'}commit"
        git -c core.hooksPath=/dev/null worktree add -q -b '${folders[1]}' '../${folders[1]}' "${'$'}commit"
        printf '%s\n' "${'$'}commit"
    """
            .trimIndent()
}
