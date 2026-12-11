package moe.shizuku.manager.storage

/** Storage proxy failure categories aligned with the server's `storage:<code>:` prefixes. */
enum class StorageError {
    NO_SERVICE,
    NO_SPACE,
    DENIED,
    NOT_FOUND,
    IO,
    CANCELLED,
    UNKNOWN;

    companion object {
        fun parse(message: String?): StorageError {
            if (message == null) return UNKNOWN
            val marker = "storage:"
            var index = message.indexOf(marker)
            while (index >= 0) {
                val end = message.indexOf(':', index + marker.length)
                if (end > 0) {
                    when (message.substring(index + marker.length, end)) {
                        "no_space" -> return NO_SPACE
                        "denied" -> return DENIED
                        "not_found" -> return NOT_FOUND
                        "cancelled" -> return CANCELLED
                        "io" -> return IO
                    }
                }
                index = message.indexOf(marker, index + marker.length)
            }
            if (message.contains("not running") || message.contains("binder haven't been received")) {
                return NO_SERVICE
            }
            if (message.contains("SecurityException") || message.contains("Permission Denial")) {
                return DENIED
            }
            return UNKNOWN
        }
    }
}
