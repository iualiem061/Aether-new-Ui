package com.aethergui.app.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.decodeFromJsonElement
import java.io.File
import java.util.UUID

/**
 * Profiles persisted as a single JSON document in the app's private storage.
 * WARP identities stay separate (they belong to the core, see AetherArgs).
 */
class ProfileStore(context: Context) {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val filesDir = context.filesDir
    private val file = File(filesDir, "profiles.json")

    private val _profiles = MutableStateFlow(read())
    val profiles: StateFlow<List<Profile>> = _profiles.asStateFlow()

    private fun read(): List<Profile> {
        if (!file.exists()) return emptyList()
        val parsed = runCatching {
            // Per-element tolerant decode: one profile with an unknown enum
            // value (written by a newer/other build) must not silently
            // wipe the whole list.
            val root = json.parseToJsonElement(file.readText())
            val array = root as? JsonArray ?: return@runCatching emptyList<Profile>()
            array.mapNotNull { element ->
                runCatching { json.decodeFromJsonElement<Profile>(element) }.getOrNull()
            }
        }.getOrElse {
            // Never let the next write destroy a corrupt-but-recoverable file.
            runCatching { file.copyTo(File(filesDir, "profiles.json.bak"), overwrite = true) }
            emptyList()
        }
        return normalizeIds(parsed)
    }

    /**
     * Guarantee the invariant the UI relies on: every profile id is
     * non-blank and unique. LazyColumn keys by id and throws
     * IllegalArgumentException on duplicates — legacy/backup data with
     * blank or repeated ids crashed the Servers tab on every open.
     * First occurrence keeps its id (active-profile references stay
     * valid); later duplicates/blanks get a fresh UUID.
     */
    internal fun normalizeIds(list: List<Profile>): List<Profile> {
        val seen = HashSet<String>()
        return list.map { profile ->
            if (profile.id.isBlank() || !seen.add(profile.id)) {
                val fresh = UUID.randomUUID().toString()
                seen.add(fresh)
                profile.copy(id = fresh)
            } else {
                profile
            }
        }
    }

    private fun write(list: List<Profile>) {
        runCatching { file.writeText(json.encodeToString(list)) }
        _profiles.update { list }
    }

    fun byId(id: String?): Profile? = _profiles.value.firstOrNull { it.id == id }

    fun add(profile: Profile): Profile {
        val withId = if (profile.id.isBlank() || _profiles.value.any { it.id == profile.id }) {
            profile.copy(id = UUID.randomUUID().toString())
        } else {
            profile
        }
        write(_profiles.value + withId)
        return withId
    }

    /** One write + one flow emission for bulk subscription refreshes. */
    fun replaceAll(list: List<Profile>) {
        write(normalizeIds(list))
    }

    fun replace(profile: Profile) {
        write(_profiles.value.map { if (it.id == profile.id) profile else it })
    }

    fun upsert(profile: Profile) {
        if (_profiles.value.any { it.id == profile.id }) replace(profile) else add(profile)
    }

    fun delete(id: String) {
        // v1.0.17: the profile's private identity directory goes with it;
        // a deleted config must not leave its registration behind.
        runCatching {
            val dir = AetherArgs.identityDir(filesDir, id)
            dir.listFiles()?.forEach { it.delete() }
            dir.delete()
        }
        write(_profiles.value.filterNot { it.id == id })
    }

    fun toggleFavorite(id: String) {
        write(_profiles.value.map { if (it.id == id) it.copy(favorite = !it.favorite) else it })
    }

    fun importJson(text: String): Profile? = runCatching {
        val raw = extractPayload(text) ?: return null
        val p = json.decodeFromString<Profile>(raw)
        // Imported profiles always get a fresh id so two devices can exchange the same profile.
        add(p.copy(id = UUID.randomUUID().toString(), favorite = false))
    }.getOrNull()

    fun exportProfile(profile: Profile): String = json.encodeToString(profile)

    fun exportAll(): String = json.encodeToString(
        BackupFile(profiles = _profiles.value),
    )

    /** Accepts bare JSON, aether://profile?d=... links or any text with an embedded payload. */
    fun importBackup(text: String): Int = runCatching {
        val payload = extractPayload(text) ?: text
        val backup = json.decodeFromString<BackupFile>(payload)
        write(_profiles.value + backup.profiles.map { it.copy(id = UUID.randomUUID().toString()) })
        backup.profiles.size
    }.getOrDefault(0)

    private fun extractPayload(text: String): String? {
        val trimmed = text.trim()
        val marker = "aether://profile?d="
        return when {
            trimmed.startsWith("{") -> trimmed
            trimmed.contains(marker) -> runCatching {
                String(Base64Url.decode(trimmed.substringAfter(marker).substringBefore('&')))
            }.getOrNull()
            else -> null
        }
    }

    private object Base64Url {
        fun decode(text: String): ByteArray =
            android.util.Base64.decode(text, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
    }

    companion object {
        fun encodePayload(profile: Profile, json: Json = Json { ignoreUnknownKeys = true }): String {
            val bytes = json.encodeToString(profile).toByteArray(Charsets.UTF_8)
            return android.util.Base64.encodeToString(bytes, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
        }
    }
}
