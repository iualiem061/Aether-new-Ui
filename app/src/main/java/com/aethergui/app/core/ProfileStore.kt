package com.aethergui.app.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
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

    private fun read(): List<Profile> =
        // AtomicFile: a torn write falls back to profiles.json.bak instead
        // of decoding as "no profiles" and wiping the user's configs.
        AtomicFile.readDecoded(file) { json.decodeFromString<List<Profile>>(it) }
            ?: emptyList()

    private fun write(list: List<Profile>) {
        // Flow first (UI truth), disk on the coalescing writer: with
        // thousands of public configs the encode+rewrite is megabytes
        // and used to freeze single delete/import/favourite taps.
        _profiles.update { list }
        AsyncFileWriter.schedule("profiles") {
            runCatching { AtomicFile.write(file, json.encodeToString(list)) }
        }
    }

    /** Many profiles, ONE flow emission and ONE disk write (pasted
     *  link lists used to upsert one by one = full rewrite per link). */
    fun addAll(newProfiles: List<Profile>): List<Profile> {
        if (newProfiles.isEmpty()) return emptyList()
        val withIds = newProfiles.map {
            if (it.id.isBlank()) it.copy(id = UUID.randomUUID().toString()) else it
        }
        write(_profiles.value + withIds)
        return withIds
    }

    fun byId(id: String?): Profile? = _profiles.value.firstOrNull { it.id == id }

    fun add(profile: Profile): Profile {
        val withId = if (profile.id.isBlank()) profile.copy(id = UUID.randomUUID().toString()) else profile
        write(_profiles.value + withId)
        return withId
    }

    fun replace(profile: Profile) {
        write(_profiles.value.map { if (it.id == profile.id) profile else it })
    }

    /**
     * Whole-list replace in ONE write, for subscription refreshes: a free
     * source lands 500-5,000 profiles at once, and per-profile add/replace
     * rewrote profiles.json (and re-emitted the flow) for every one.
     * [removedIds] get the same identity-directory cleanup [delete] does.
     */
    fun replaceAll(list: List<Profile>, removedIds: Set<String> = emptySet()) {
        write(list)
        if (removedIds.isNotEmpty()) {
            AsyncFileWriter.schedule("profiles-cleanup-" + System.nanoTime()) {
                removedIds.forEach { id -> cleanupRemoved(id) }
            }
        }
    }

    /** Health journal + identity directory of a removed config. File
     *  work: only ever called on the writer thread. */
    private fun cleanupRemoved(id: String) {
        runCatching { ConfigHealthStore.forget(id) }
        runCatching {
            val dir = AetherArgs.identityDir(filesDir, id)
            dir.listFiles()?.forEach { it.delete() }
            dir.delete()
        }
    }

    fun upsert(profile: Profile) {
        if (_profiles.value.any { it.id == profile.id }) replace(profile) else add(profile)
    }

    fun delete(id: String) {
        // List first, file cleanup on the writer: a single delete with
        // thousands of configs must never hang the UI thread.
        write(_profiles.value.filterNot { it.id == id })
        AsyncFileWriter.schedule("profiles-cleanup-$id") { cleanupRemoved(id) }
    }

    /** Bulk delete in ONE write: removing a public subscription can mean
     *  5,000+ configs; per-config delete rewrote profiles.json and
     *  re-emitted the flow for every one and froze the UI ("stuck deleting"). */
    fun deleteMany(ids: Set<String>) {
        if (ids.isEmpty()) return
        write(_profiles.value.filterNot { it.id in ids })
        AsyncFileWriter.schedule("profiles-cleanup-" + System.nanoTime()) {
            runCatching { ConfigHealthStore.forgetMany(ids) }
            ids.forEach { id ->
                runCatching {
                    val dir = AetherArgs.identityDir(filesDir, id)
                    dir.listFiles()?.forEach { it.delete() }
                    dir.delete()
                }
            }
        }
    }

    fun toggleFavorite(id: String) {
        write(_profiles.value.map { if (it.id == id) it.copy(favorite = !it.favorite) else it })
    }

    fun importJson(text: String): Profile? = runCatching {
        val raw = extractPayload(text) ?: return null
        val p = json.decodeFromString<Profile>(raw)
        // Imported profiles always get a fresh id so two devices can exchange the same profile.
        // They also start a fresh limit allowance: the sender's spent
        // bytes / half-run validity clock are not the importer's.
        add(
            ConfigLimits.freshAllowance(
                p.copy(id = UUID.randomUUID().toString(), favorite = false),
                System.currentTimeMillis(),
            ),
        )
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
