package com.commandcentre.app.device

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

data class ContactEntry(val contactId: Long, val name: String, val number: String, val starred: Boolean)

object ContactsHelper {
    fun hasPermission(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun canCallDirect(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

    fun load(ctx: Context, query: String, starredOnly: Boolean): List<ContactEntry> {
        if (!hasPermission(ctx)) return emptyList()
        val proj = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.STARRED,
        )
        var sel: String? = null
        var args: Array<String>? = null
        if (starredOnly) {
            sel = "${ContactsContract.CommonDataKinds.Phone.STARRED} = 1"
        } else if (query.isNotBlank()) {
            sel = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ? OR ${ContactsContract.CommonDataKinds.Phone.NUMBER} LIKE ?"
            args = arrayOf("%$query%", "%$query%")
        }
        val out = mutableListOf<ContactEntry>()
        val seen = mutableSetOf<String>()
        try {
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI, proj, sel, args,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC",
            )?.use { c ->
                while (c.moveToNext() && out.size < 400) {
                    val number = c.getString(2) ?: continue
                    val id = c.getLong(0)
                    if (!seen.add("$id:" + digits(number).takeLast(10))) continue
                    out += ContactEntry(id, c.getString(1) ?: number, number, c.getInt(3) == 1)
                }
            }
        } catch (e: Exception) { }
        return out
    }

    fun digits(n: String) = n.filter { it.isDigit() }

    /** WhatsApp wants an international number without "+". Defaults to India (+91) for 10-digit numbers. */
    fun waNumber(n: String): String {
        val d = digits(n)
        return when {
            n.trim().startsWith("+") -> d
            d.length == 10 -> "91$d"
            d.length == 11 && d.startsWith("0") -> "91" + d.drop(1)
            else -> d
        }
    }

    fun call(ctx: Context, number: String) {
        val action = if (canCallDirect(ctx)) Intent.ACTION_CALL else Intent.ACTION_DIAL
        DeviceControls.open(ctx, Intent(action, Uri.parse("tel:" + Uri.encode(number))))
    }

    fun sms(ctx: Context, number: String, text: String = "") {
        DeviceControls.open(ctx, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))).putExtra("sms_body", text))
    }

    fun whatsapp(ctx: Context, number: String, text: String = "") {
        val url = "https://wa.me/" + waNumber(number) + if (text.isNotBlank()) "?text=" + Uri.encode(text) else ""
        DeviceControls.open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    fun email(ctx: Context, to: String = "", subject: String = "") {
        DeviceControls.open(ctx, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + to)).putExtra(Intent.EXTRA_SUBJECT, subject))
    }

    fun openContacts(ctx: Context) {
        DeviceControls.open(ctx, Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI))
    }
}
