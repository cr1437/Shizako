package moe.shizuku.manager.model

/**
 * The privileged identity the running server reports through Shizuku.getUid().
 *
 * Keep the mapping in one place: the home card, activation status and saved launch
 * method all need to agree, and treating every non-root server as "adb" silently
 * mislabels a server launched through the Samsung system-UID path.
 */
enum class ServerIdentity(val uid: Int, val label: String) {
    ROOT(0, "root"),
    SYSTEM(1000, "system"),
    ADB(2000, "adb");

    companion object {
        fun fromUid(uid: Int): ServerIdentity = when (uid) {
            ROOT.uid -> ROOT
            SYSTEM.uid -> SYSTEM
            else -> ADB
        }
    }
}
