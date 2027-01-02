package com.flurai.app.core.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The key scheme of the phone's settings file. Every account that ever used this phone keeps its
 * profile, settings and sync bookkeeping in one DataStore as "<uid>.<name>"; nothing outside this
 * file builds or takes apart such a key.
 */
object UserKeys {
    /** Sync cursors and hashes live under this name prefix and are never copied to the cloud. */
    private const val SYNC = "sync."

    /** What only matters on this phone lives under this name prefix and is never copied to the cloud either. */
    private const val PHONE = "phone."

    private fun name(uid: String, name: String) = "$uid.$name"

    fun boolean(uid: String, name: String) = booleanPreferencesKey(name(uid, name))
    fun int(uid: String, name: String) = intPreferencesKey(name(uid, name))
    fun string(uid: String, name: String) = stringPreferencesKey(name(uid, name))

    /** A value that stays on this phone: not in the cloud copy, but moved and wiped with the account. */
    fun phoneString(uid: String, name: String) = stringPreferencesKey(name(uid, "$PHONE$name"))

    /** The sync bookkeeping keys of [uid]. */
    internal fun sync(uid: String, name: String) = longPreferencesKey(name(uid, "$SYNC$name"))
    internal fun syncString(uid: String, name: String) = stringPreferencesKey(name(uid, "$SYNC$name"))
    internal fun syncInt(uid: String, name: String) = intPreferencesKey(name(uid, "$SYNC$name"))

    internal fun belongsTo(key: Preferences.Key<*>, uid: String) = key.name.startsWith("$uid.")
    internal fun isSync(key: Preferences.Key<*>, uid: String) = key.name.startsWith("$uid.$SYNC")
    internal fun isPhoneOnly(key: Preferences.Key<*>, uid: String) = key.name.startsWith("$uid.$PHONE")
    internal fun shortName(key: Preferences.Key<*>, uid: String) = key.name.removePrefix("$uid.")

    /** The level key marks "has a profile" (see StudyProfileRepository). */
    const val LEVEL = "level"
}

/** Where a sync left off: the cloud time already merged, and the phone time already uploaded. */
data class SyncCursors(val pull: Long, val push: Long)

/**
 * Whole-account operations on the settings file: copy an account's settings to and from the cloud,
 * move them to another account, wipe them, and keep the sync cursors. The two repositories that
 * read and write single settings (SettingsRepository, StudyProfileRepository) use [UserKeys] directly.
 */
@Singleton
class UserPreferences @Inject constructor(private val dataStore: DataStore<Preferences>) {

    /** Whether [uid] has a profile on this phone (onboarding was done). */
    suspend fun hasProfile(uid: String): Boolean = dataStore.data.first()[UserKeys.string(uid, UserKeys.LEVEL)] != null

    /** Every account with a profile on this phone: its uid and the level it chose. */
    suspend fun levelsByUid(): Map<String, String> =
        dataStore.data.first().asMap().entries.mapNotNull { (key, value) ->
            key.name.takeIf { it.endsWith(".${UserKeys.LEVEL}") }?.removeSuffix(".${UserKeys.LEVEL}")?.let { it to value.toString() }
        }.toMap()

    // -- the cloud copy --------------------------------------------------------------------------

    /** Profile and settings of [uid] by name (without the uid), for the cloud copy. Sync bookkeeping and what belongs to this phone are left out. */
    suspend fun export(uid: String): Map<String, Any> =
        dataStore.data.first().asMap().entries
            .filter { UserKeys.belongsTo(it.key, uid) && !UserKeys.isSync(it.key, uid) && !UserKeys.isPhoneOnly(it.key, uid) }
            .associate { UserKeys.shortName(it.key, uid) to it.value }

    /**
     * Writes values read back from the cloud. The cloud returns every whole number as a Long, and
     * every setting that is a number is an Int, so Longs become Ints.
     */
    suspend fun import(uid: String, values: Map<*, *>) {
        dataStore.edit { prefs ->
            values.forEach { (name, value) ->
                val key = "$name"
                when (value) {
                    is Boolean -> prefs[UserKeys.boolean(uid, key)] = value
                    is Long -> prefs[UserKeys.int(uid, key)] = value.toInt()
                    is Int -> prefs[UserKeys.int(uid, key)] = value
                    is String -> prefs[UserKeys.string(uid, key)] = value
                }
            }
        }
    }

    // -- accounts --------------------------------------------------------------------------------

    /** Moves [from]'s settings to [to] (replacing [to]'s); [to]'s sync cursors start over so everything is uploaded. */
    suspend fun move(from: String, to: String) {
        dataStore.edit { prefs ->
            movePrefixedKeys(prefs, from, to)
            prefs.remove(pullKey(to))
            prefs.remove(pushKey(to))
        }
    }

    /** Deletes everything this phone holds for [uid]. */
    suspend fun wipe(uid: String) {
        dataStore.edit { prefs -> prefs.asMap().keys.filter { UserKeys.belongsTo(it, uid) }.forEach { prefs.remove(it) } }
    }

    // -- sync bookkeeping ------------------------------------------------------------------------

    private fun pullKey(uid: String) = UserKeys.sync(uid, "pull")
    private fun pushKey(uid: String) = UserKeys.sync(uid, "push")
    private fun metaKey(uid: String, part: String) = UserKeys.sync(uid, "meta.$part")
    private fun pushLeftKey(uid: String) = UserKeys.syncInt(uid, "pushLeft")

    suspend fun cursors(uid: String): SyncCursors {
        val prefs = dataStore.data.first()
        return SyncCursors(prefs[pullKey(uid)] ?: 0L, prefs[pushKey(uid)] ?: 0L)
    }

    suspend fun saveCursors(uid: String, cursors: SyncCursors) {
        dataStore.edit {
            it[pullKey(uid)] = cursors.pull
            it[pushKey(uid)] = cursors.push
        }
    }

    /** Makes the next sync upload everything. */
    suspend fun markAllDirty(uid: String) {
        dataStore.edit { it[pushKey(uid)] = 0L }
    }

    /** How many cards the last push left for the next sync when it was cut short (see SyncEngine's push limit). */
    suspend fun pushLeft(uid: String): Int = dataStore.data.first()[pushLeftKey(uid)] ?: 0

    suspend fun savePushLeft(uid: String, left: Int) {
        dataStore.edit { if (left == 0) it.remove(pushLeftKey(uid)) else it[pushLeftKey(uid)] = left }
    }

    /**
     * A fingerprint of one whole-document item ("channels", "decks" or "settings") as this phone last
     * uploaded or took it from the cloud; null when it never did. If the item still has this
     * fingerprint, this phone has not changed it since, so the cloud's version may replace it.
     */
    suspend fun uploadedHash(uid: String, part: String): Long? = dataStore.data.first()[metaKey(uid, part)]

    suspend fun saveUploadedHash(uid: String, part: String, hash: Long) {
        dataStore.edit { it[metaKey(uid, part)] = hash }
    }

    private fun deckHashKey(uid: String) = UserKeys.syncString(uid, "decks")

    /**
     * A fingerprint per deck key of each deck as this phone last uploaded or took it (see [uploadedHash]).
     * A key listed here whose deck is gone was deleted on this phone, so the deletion is uploaded.
     */
    suspend fun deckHashes(uid: String): Map<String, Long> =
        dataStore.data.first()[deckHashKey(uid)].orEmpty().split(';').mapNotNull { entry ->
            val (key, hash) = entry.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
            hash.toLongOrNull()?.let { key to it }
        }.toMap()

    suspend fun saveDeckHashes(uid: String, hashes: Map<String, Long>) {
        dataStore.edit { prefs -> prefs[deckHashKey(uid)] = hashes.entries.joinToString(";") { "${it.key}=${it.value}" } }
    }
}

/** Copies every "<from>.x" key to "<to>.x" (overwriting) and removes the originals. */
internal fun movePrefixedKeys(prefs: MutablePreferences, from: String, to: String) {
    val prefix = "$from."
    prefs.asMap().entries.filter { it.key.name.startsWith(prefix) }.forEach { (key, value) ->
        val name = to + "." + key.name.removePrefix(prefix)
        @Suppress("UNCHECKED_CAST")
        when (value) {
            is Boolean -> prefs[booleanPreferencesKey(name)] = value
            is Int -> prefs[intPreferencesKey(name)] = value
            is Long -> prefs[longPreferencesKey(name)] = value
            is Float -> prefs[floatPreferencesKey(name)] = value
            is Double -> prefs[doublePreferencesKey(name)] = value
            is String -> prefs[stringPreferencesKey(name)] = value
            is Set<*> -> prefs[stringSetPreferencesKey(name)] = value as Set<String>
        }
        prefs.remove(key)
    }
}
