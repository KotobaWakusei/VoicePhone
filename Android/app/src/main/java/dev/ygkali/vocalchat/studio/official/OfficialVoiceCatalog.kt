package dev.ygkali.vocalchat.studio.official

import android.content.Context
import dev.ygkali.vocalchat.core.ModelDownload
import org.json.JSONObject

/** One release asset of an official voice pack: a weight checkpoint or a references archive. */
data class OfficialVoiceAsset(
    val file: String,
    val url: String,
    val bytes: Long,
    val sha256: String,
    val unpack: Boolean,
) {
    fun download() = ModelDownload(url, bytes, sha256)
}

/** Metadata of the role's prompt clip inside references.zip (used as the import reference). */
data class OfficialVoiceReference(
    val zipEntry: String,
    val transcript: String,
    val language: String,
    val seconds: Double,
)

/** A downloadable official role: GPT checkpoint + SoVITS weights + reference audio archive. */
data class OfficialVoiceRole(
    val id: String,
    val displayName: String,
    val assets: List<OfficialVoiceAsset>,
    val reference: OfficialVoiceReference? = null,
) {
    val totalBytes = assets.sumOf { it.bytes }
    val referencesZip = assets.firstOrNull { it.unpack }
}

/** Parses assets/official_voices.json: the three prebuilt GPT-SoVITS voice packs. */
class OfficialVoiceCatalog private constructor(
    val baseUrl: String,
    val roles: List<OfficialVoiceRole>,
) {
    fun role(roleId: String) = roles.firstOrNull { it.id == roleId }

    companion object {
        const val ASSET_NAME = "official_voices.json"
        const val DEFAULT_BASE_URL = "https://github.com/KotobaWakusei/VoicePhone/releases/download/voicephone-voices-v1"
        const val DOWNLOAD_ROOT = "official-voices"
        const val REFERENCES_DIRECTORY = "references"

        fun load(context: Context): OfficialVoiceCatalog {
            val catalog = context.assets.open(ASSET_NAME).bufferedReader().use { JSONObject(it.readText()) }
            val baseUrl = catalog.optString("baseUrl", DEFAULT_BASE_URL)
            val roles = catalog.getJSONArray("roles").let { array ->
                (0 until array.length()).map { index ->
                    val role = array.getJSONObject(index)
                    OfficialVoiceRole(
                        role.getString("id"),
                        role.getString("displayName"),
                        role.getJSONArray("assets").let { assets ->
                            (0 until assets.length()).map { position ->
                                val asset = assets.getJSONObject(position)
                                val file = asset.getString("file")
                                OfficialVoiceAsset(file, "$baseUrl/$file", asset.getLong("bytes"),
                                    asset.getString("sha256"), asset.optBoolean("unpack", false))
                            }
                        },
                        role.optJSONObject("reference")?.let { meta ->
                            OfficialVoiceReference(meta.getString("zipEntry"), meta.getString("transcript"),
                                meta.optString("language", "ja"), meta.optDouble("seconds", 0.0))
                        },
                    )
                }
            }
            check(roles.isNotEmpty()) { "official_voices.json lists no roles" }
            return OfficialVoiceCatalog(baseUrl, roles)
        }
    }
}
