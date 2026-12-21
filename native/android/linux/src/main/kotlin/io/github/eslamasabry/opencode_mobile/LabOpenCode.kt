package io.github.eslamasabry.opencode_mobile

/** App-authored environment overlay for the phone server and its cold restart. */
public object LabOpenCode {
    public const val FILE: String = ".lab-oc-v1"
    public val launch: String =
        """
        if [ -f /root/.lab-oc-v1 ] && [ ! -L /root/.lab-oc-v1 ] &&
           [ "$(timeout 5 opencode2 --version 2>/dev/null || true)" = "opencode v2.5.1" ]; then
            lab_choice=$(head -c 80 /root/.lab-oc-v1 2>/dev/null || true)
            case "${'$'}lab_choice" in
                Balanced) export OPENCODE_CONFIG_CONTENT='{"compaction":{"auto":true,"keep":{"tokens":15000}}}' ;;
                Economy) export OPENCODE_CONFIG_CONTENT='{"compaction":{"auto":true,"background":false,"keep":{"tokens":10000}}}' ;;
                Performance) export OPENCODE_CONFIG_CONTENT='{"compaction":{"auto":true,"keep":{"tokens":30000}}}' ;;
                Manual) export OPENCODE_CONFIG_CONTENT='{"compaction":{"auto":false,"background":false}}' ;;
            esac
            unset lab_choice
        fi
        """
            .trimIndent() + "\n"
}
