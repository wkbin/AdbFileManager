package data.remote.adb

internal fun directorySizeCommand(path: String): String {
    val quoted = "'${path.replace("'", "'\\''")}'"
    return "set -o pipefail; cd $quoted && find . -type f -exec stat -c '%s' {} + | " +
        "awk '{ total += \$1 } END { printf \"%.0f\\n\", total }'"
}
