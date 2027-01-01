package com.pockettrack.app

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONArray
import org.json.JSONObject

class TransactionNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName.lowercase()
        val supported = listOf("bca", "blu", "saqu", "gopay", "gojek", "shopee", "ovo", "dana", "bank")
        if (supported.none { pkg.contains(it) }) return
        val extras = sbn.notification.extras
        val title = extras.getCharSequence("android.title")?.toString().orEmpty()
        val body = extras.getCharSequence("android.text")?.toString().orEmpty()
        val text = "$title $body"
        val amountRegex = Regex("""(?i)(?:rp\.?\s*)?([0-9][0-9.,]{2,})""")
        val match = amountRegex.find(text) ?: return
        val amount = match.groupValues[1].replace(".", "").replace(",", "").toLongOrNull() ?: return
        if (amount <= 0) return
        val lower = text.lowercase()
        val isIncome = listOf("diterima", "masuk", "received", "refund", "cashback").any { lower.contains(it) }
        val prefs = getSharedPreferences("pockettrack", MODE_PRIVATE)
        val rows = JSONArray(prefs.getString("transactions", "[]"))
        val key = "${sbn.key}:$amount"
        for (i in 0 until rows.length()) if (rows.optJSONObject(i)?.optString("key") == key) return
        rows.put(JSONObject().apply {
            put("key", key); put("time", System.currentTimeMillis()); put("type", if (isIncome) "Pemasukan" else "Pengeluaran")
            put("amount", amount); put("note", text.take(180)); put("source", sbn.packageName); put("category", "Lainnya")
        })
        prefs.edit().putString("transactions", rows.toString()).apply()
    }
}
