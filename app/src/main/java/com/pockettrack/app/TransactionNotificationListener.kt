package com.pockettrack.app

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

class TransactionNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName.lowercase(Locale.ROOT)

        // Restore the broader bank/e-wallet compatibility from the working build.
        // The transaction-content check below prevents unrelated numeric notifications
        // from being recorded merely because their package contains "bank".
        val supportedPackages = listOf(
            "bca", "blu", "saqu", "bank", "jago",
            "gopay", "gojek", "shopee", "ovo", "dana"
        )
        if (supportedPackages.none { pkg.contains(it) }) return

        val extras = sbn.notification.extras
        // Bank apps often put the transaction details in BIG_TEXT or TEXT_LINES,
        // not in android.text. Read every standard notification text field.
        val title = extras.getCharSequence("android.title")?.toString().orEmpty()
        val body = extras.getCharSequence("android.text")?.toString().orEmpty()
        val bigText = extras.getCharSequence("android.bigText")?.toString().orEmpty()
        val subText = extras.getCharSequence("android.subText")?.toString().orEmpty()
        val infoText = extras.getCharSequence("android.infoText")?.toString().orEmpty()
        val lines = extras.getCharSequenceArray("android.textLines")
            ?.mapNotNull { it?.toString() }.orEmpty()
        val text = (listOf(title, body, bigText, subText, infoText) + lines)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" — ")
        if (text.isBlank()) return

        val lower = text.lowercase(Locale.ROOT)
        val amount = extractRupiah(text) ?: return
        if (amount <= 0L) return

        // Direction-specific phrases first. Include common Indonesian bank wording
        // such as "Transaksi Debit" and "Transaksi Kredit".
        val incomeMarkers = listOf(
            "you received", "received idr", "received rp",
            "dana masuk", "uang masuk", "transfer masuk",
            "menerima transfer", "diterima dari", "berhasil menerima",
            "top up berhasil", "cashback diterima", "refund berhasil",
            "transaksi kredit", "kredit rekening", "kredit masuk",
            "credit to", "credit received", "deposit berhasil"
        )
        val expenseMarkers = listOf(
            "berhasil mengirimkan", "mengirim dana", "transfer keluar",
            "transfer berhasil", "pembayaran berhasil", "berhasil membayar",
            "transaksi berhasil", "payment successful", "paid to",
            "purchase successful", "debit rekening", "pendebitan",
            "pembelian berhasil", "pembayaran sukses", "transaksi debit",
            "debit berhasil", "debit dari", "payment of", "payment to",
            "berhasil transfer", "anda membayar", "kamu membayar"
        )

        // Many Indonesian bank alerts use only the standalone words DEBIT/KREDIT.
        // Match them as whole words so unrelated words are not accidentally classified.
        val isIncome = incomeMarkers.any { lower.contains(it) } ||
            Regex("""\\b(kredit|credit)\\b""").containsMatchIn(lower)
        val isExpense = expenseMarkers.any { lower.contains(it) } ||
            Regex("""\\b(debit)\\b""").containsMatchIn(lower)

        // If both directions appear, or neither appears, do not guess.
        if (isIncome == isExpense) return

        val type = if (isIncome) "Pemasukan" else "Pengeluaran"
        val category = if (isIncome) "Pemasukan" else detectCategory(lower)
        val prefs = getSharedPreferences("pockettrack", MODE_PRIVATE)
        val rows = JSONArray(prefs.getString("transactions", "[]"))
        val key = "${sbn.key}:$amount"
        for (i in 0 until rows.length()) {
            if (rows.optJSONObject(i)?.optString("key") == key) return
        }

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
        prefs.edit()
            .putString("transactions", rows.toString())
            .putLong("balance", newBalance)
            .apply()
    }

    /**
     * Parse Indonesian and international currency formats:
     * Rp10.000 -> 10000
     * IDR 10,000.00 -> 10000
     * IDR 1,000,000.00 -> 1000000
     */
    private fun extractRupiah(text: String): Long? {
        val match = Regex("""(?i)(?:\\bIDR\\s*|\\bRp\\.?\\s*)([0-9][0-9.,]*)""").find(text) ?: return null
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
