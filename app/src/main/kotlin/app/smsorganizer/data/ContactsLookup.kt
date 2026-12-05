package app.smsorganizer.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import app.smsorganizer.domain.SenderKind
import app.smsorganizer.domain.Senders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

data class DeviceContact(val name: String, val number: String)

/**
 * Optional: saved contacts count as approved senders, show their names in the lists, and feed the contact search.
 * Does nothing without READ_CONTACTS. The whole contact list is read once (off the main thread) and kept in memory,
 * so rows never query the contacts provider while you scroll.
 */
class ContactsLookup(private val ctx: Context) {
    private val cache = ConcurrentHashMap<String, Boolean>()
    private val _names = MutableStateFlow<Map<String, String>>(emptyMap())
    private val _all = MutableStateFlow<List<DeviceContact>>(emptyList())

    /** senderCore -> contact name. */
    val names: StateFlow<Map<String, String>> = _names
    /** Every contact that has a phone number, sorted by name. */
    val all: StateFlow<List<DeviceContact>> = _all

    fun hasPermission() = ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun clear() = cache.clear()

    /** (Re)reads the device contacts. Safe to call often; does nothing without the permission. */
    suspend fun reload() = withContext(Dispatchers.IO) {
        if (!hasPermission()) { _names.value = emptyMap(); _all.value = emptyList(); return@withContext }
        val list = readAll(ctx)
        val map = HashMap<String, String>(list.size * 2)
        for (c in list) {
            val core = Senders.core(c.number)
            if (core.isNotEmpty() && c.name.isNotBlank()) map.putIfAbsent(core, c.name)
        }
        _all.value = list; _names.value = map
    }

    fun nameFor(address: String): String? = _names.value[Senders.core(address)]

    /** Contacts whose name or number contains [q] (case-insensitive). Empty query returns the first [limit]. */
    fun search(q: String, limit: Int = 30): List<DeviceContact> {
        val t = q.trim()
        val src = _all.value
        if (t.isEmpty()) return src.take(limit)
        val digits = t.filter { it.isDigit() }
        return src.asSequence().filter { it.name.contains(t, true) || (digits.length >= 2 && it.number.filter(Char::isDigit).contains(digits)) }.take(limit).toList()
    }

    fun isKnown(address: String): Boolean {
        if (Senders.kind(address) != SenderKind.PERSON) return false
        if (!hasPermission()) return false
        _names.value[Senders.core(address)]?.let { return true }
        return cache.getOrPut(address) {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address))
            runCatching {
                ctx.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup._ID), null, null, null)?.use { it.moveToFirst() } ?: false
            }.getOrDefault(false)
        }
    }

    private fun readAll(ctx: Context): List<DeviceContact> {
        val out = LinkedHashSet<DeviceContact>()
        runCatching {
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                null, null, "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} COLLATE NOCASE ASC",
            )?.use { c -> while (c.moveToNext()) { val n = c.getString(1)?.trim().orEmpty(); if (n.isNotEmpty()) out += DeviceContact(c.getString(0).orEmpty(), n) } }
        }
        return out.toList()
    }
}

/** Lists contacts that have a phone number, for the "Import from contacts" picker. Read-only, on-device. */
fun ContactsLookup.listAll(@Suppress("UNUSED_PARAMETER") ctx: Context): List<DeviceContact> = all.value
