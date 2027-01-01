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
        val amount = extractRupiah(text) ?: return
        if (amount <= 0L) return

        val lower = text.lowercase()
        val isIncome = listOf("diterima", "masuk", "received", "refund", "cashback", "top up berhasil").any { lower.contains(it) }
        val type = if (isIncome) "Pemasukan" else "Pengeluaran"
        val category = if (isIncome) "Pemasukan" else detectCategory(lower)
        val prefs = getSharedPreferences("pockettrack", MODE_PRIVATE)
        val rows = JSONArray(prefs.getString("transactions", "[]"))
        val key = "${sbn.key}:$amount"
        for (i in 0 until rows.length()) if (rows.optJSONObject(i)?.optString("key") == key) return

        rows.put(JSONObject().apply {
            put("key", key)
            put("time", System.currentTimeMillis())
            put("type", type)
            put("amount", amount)
            put("note", text.take(180))
            put("source", sbn.packageName)
            put("category", category)
        })
        val oldBalance = prefs.getLong("balance", 0L)
        val newBalance = if (isIncome) oldBalance + amount else oldBalance - amount
        prefs.edit().putString("transactions", rows.toString()).putLong("balance", newBalance).apply()
    }

    private fun extractRupiah(text: String): Long? {
        val regex = Regex("""(?i)(?:rp\.?\s*)?([0-9][0-9.,]*)""")
        val raw = regex.find(text)?.groupValues?.getOrNull(1) ?: return null
        val lastDot = raw.lastIndexOf('.')
        val lastComma = raw.lastIndexOf(',')
        val hasBoth = lastDot >= 0 && lastComma >= 0
        val decimalSeparator = when {
            hasBoth -> if (lastDot > lastComma) '.' else ','
            lastDot >= 0 && raw.substring(lastDot + 1).length == 2 && raw.indexOf('.') == lastDot -> '.'
            lastComma >= 0 && raw.substring(lastComma + 1).length == 2 && raw.indexOf(',') == lastComma -> ','
            else -> null
        }
        val integerPart = if (decimalSeparator != null) raw.substringBeforeLast(decimalSeparator) else raw
        return integerPart.filter { it.isDigit() }.toLongOrNull()
    }

    private fun detectCategory(text: String): String = when {
        listOf("gofood", "grabfood", "shopeefood", "resto", "restaurant", "makan", "coffee", "kopi", "food").any { it in text } -> "Makanan"
        listOf("bensin", "pertamina", "transport", "angkot", "taksi", "taxi", "parkir", "tol", "bus", "kereta", "grab", "gojek").any { it in text } -> "Transportasi"
        listOf("shopee", "tokopedia", "lazada", "belanja", "marketplace").any { it in text } -> "Belanja"
        listOf("listrik", "pln", "pulsa", "internet", "wifi", "tagihan", "pdam").any { it in text } -> "Tagihan"
        listOf("apotek", "rumah sakit", "klinik", "obat", "health").any { it in text } -> "Kesehatan"
        listOf("bioskop", "netflix", "spotify", "game", "hiburan").any { it in text } -> "Hiburan"
        listOf("transfer", "kirim dana", "sesama rekening").any { it in text } -> "Transfer"
        else -> "Lainnya"
    }
}
