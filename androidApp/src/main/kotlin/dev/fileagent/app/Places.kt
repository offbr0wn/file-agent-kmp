package dev.fileagent.app

import dev.fileagent.app.data.Vault
import org.json.JSONObject

/** Where a place is. [key] is what places.json saves, so old saves still load. */
enum class PlaceType(val key: String) {
    Local("local"),
    Smb("smb"),
    ;

    companion object {
        /** Anything unknown is a phone folder, as before. */
        fun from(key: String?) = entries.firstOrNull { it.key == key } ?: Local
    }
}

/** A folder the AI is allowed to use: on the phone, or an SMB share on a NAS. */
data class PlaceConfig(
    val name: String,
    val type: PlaceType,
    val enabled: Boolean = true,
    val localPath: String = "",
    val host: String = "",
    val share: String = "",
    val folder: String = "",
    val user: String = "",
    val password: String = "",
    /** The NAS's own name, like SHASHANK-NAS. Blank until known. */
    val server: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("name", name).put("type", type.key).put("enabled", enabled)
        .put("localPath", localPath).put("host", host).put("share", share)
        .put("folder", folder).put("user", user).put("password", Vault.seal(password).orEmpty()) // not saved if it can't be locked
        .put("server", server)

    companion object {
        fun fromJson(o: JSONObject) = PlaceConfig(
            name = o.optString("name"), type = PlaceType.from(o.optString("type")),
            enabled = o.optBoolean("enabled", true), localPath = o.optString("localPath"),
            host = o.optString("host"), share = o.optString("share"), folder = o.optString("folder"),
            user = o.optString("user"), password = Vault.open(o.optString("password")),
            server = o.optString("server"),
        )
    }
}
