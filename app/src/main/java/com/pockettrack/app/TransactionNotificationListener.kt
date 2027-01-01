package com.pockettrack.app

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONArray
import org.json.JSONObject

class TransactionNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName.lowercase()
        // Keep this allowlist narrow. A generic "bank" match also catches unrelated apps.
        val supportedPackages = listOf(
            "bca", "blu", "bankjago", "banksaqu", "saqu",
            "gopay", "gojek", "shopeepay", "ovo", "dana"
        )
        if (supportedPackages.none { pkg.contains(it) }) return

        val extras = sbn.notification.extras
        val title = extras.getCharSequence("android.title")?.toString().orEmpty()
        val body = extras.getCharSequence("android.text")?.toString().orEmpty()
        val text = listOf(title, body).filter { it.isNotBlank() }.joinToString(" — ")
        if (text.isBlank()) return

        val lower = text.lowercase()

        // Reject marketing content before looking for an amount. Promotional prices
        // (Rp27, 10RB, 20ribuan, etc.) are not proof that a transaction occurred.
        val promoMarkers = listOf(
            "promo", "promosi", "diskon", "discount", "cashback hingga",
            "voucher", "kupon", "flash sale", "flashsale", "limited offer",
            "harga spesial", "special price", "spesial", "sale",
            "termurah", "buruan", "cobain",
            "serba", "gratis", "barang kedua", "puncak",
            "token pln setengah harga", "bayar 10rb", "20ribuan"
        )
        if (promoMarkers.any { lower.contains(it) }) return

        // Parse currency only after the notification has passed the marketing filter.
        val amount = extractRupiah(text) ?: return
        if (amount <= 0L) return

        // Require explicit transaction language. A currency amount alone must never
        // turn a general notification, chat, ad, or app update into an expense.
        val incomeMarkers = listOf(
            "you received", "received idr", "dana masuk", "uang masuk",
            "transfer masuk", "menerima transfer", "diterima dari",
            "berhasil menerima", "top up berhasil", "cashback diterima",
            "refund berhasil", "rekening anda dikredit", "kredit masuk",
            "saldo sudah masuk ke rekeningmu", "saldo sudah masuk",
            "saldo masuk ke rekening", "saldo masuk"
        )
        val expenseMarkers = listOf(
            "berhasil mengirimkan dana", "mengirim dana sebesar", "transfer keluar",
            "transfer berhasil", "pembayaran berhasil", "berhasil membayar",
            "payment successful", "paid to", "purchase successful",
            "debit rekening", "pendebitan", "pembelian berhasil",
            "pembayaran sukses", "anda membayar", "transaksi debit",
            "berhasil melakukan pembayaran", "pembayaran telah berhasil",
            "pembayaran telah dilakukan", "transaksi pembayaran berhasil"
        )
        val isIncome = incomeMarkers.any { lower.contains(it) }
        val isExpense = expenseMarkers.any { lower.contains(it) }
        // Ambiguous notifications are ignored, never defaulted to expense.
        if (isIncome == isExpense) return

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
        val match = Regex("""(?i)(?:\bIDR\s*|\bRp\.?\s*)([0-9][0-9.,]*)""").find(text) ?: return null
        val raw = match.groupValues[1]
        val dot = raw.lastIndexOf('.')
        val comma = raw.lastIndexOf(',')
        val decimalSeparator = when {
            dot >= 0 && comma >= 0 -> if (dot > comma) '.' else ','
            dot >= 0 && raw.substring(dot + 1).length == 2 && raw.indexOf('.') == dot -> '.'
            comma >= 0 && raw.substring(comma + 1).length == 2 && raw.indexOf(',') == comma -> ','
            else -> null
        }
        val integerPart = if (decimalSeparator != null) raw.substringBeforeLast(decimalSeparator) else raw
        return integerPart.filter { it.isDigit() }.toLongOrNull()
    }

    private fun detectCategory(text: String): String = when {
        listOf("gofood", "grabfood", "shopeefood", "resto", "restaurant", "makan", "coffee", "kopi", "food").any { it in text } -> "Makanan"
        listOf("bensin", "pertamina", "transport", "angkot", "taksi", "taxi", "parkir", "tol", "bus", "kereta", "grab", "gojek", "gocar", "goride").any { it in text } -> "Transportasi"
        listOf("shopee", "tokopedia", "lazada", "belanja", "marketplace").any { it in text } -> "Belanja"
        listOf("listrik", "pln", "pulsa", "internet", "wifi", "tagihan", "pdam").any { it in text } -> "Tagihan"
        listOf("apotek", "rumah sakit", "klinik", "obat", "health").any { it in text } -> "Kesehatan"
        listOf("bioskop", "netflix", "spotify", "game", "hiburan").any { it in text } -> "Hiburan"
        listOf("transfer", "kirim dana", "sesama rekening").any { it in text } -> "Transfer"
        else -> "Lainnya"
    }
}
