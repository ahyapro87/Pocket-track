package com.pockettrack.app

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.room.Room
import com.pockettrack.app.data.FinanceTransaction
import com.pockettrack.app.data.PocketTrackDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale

class NotificationTransactionListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val database by lazy {
        Room.databaseBuilder(applicationContext, PocketTrackDatabase::class.java, "pockettrack.db").build()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val app = paymentApp(sbn.packageName) ?: return
        val extras = sbn.notification.extras ?: return
        val title = extras.getCharSequence("android.title")?.toString().orEmpty().trim()
        val body = extras.getCharSequence("android.bigText")?.toString()
            ?.takeIf { it.isNotBlank() }
            ?: extras.getCharSequence("android.text")?.toString().orEmpty()
        val message = "$title $body".trim()
        if (message.isBlank()) return

        val amount = parseAmount(message) ?: return
        val lower = message.lowercase(Locale.ROOT)
        val incoming = listOf("menerima", "diterima", "uang masuk", "transfer masuk", "refund").any { it in lower }
        val outgoing = listOf("berhasil", "dibayar", "pembayaran", "transaksi", "transfer", "qr", "purchase", "debit", "keluar").any { it in lower }
        if (!incoming && !outgoing) return

        val merchant = (title.ifBlank { body.substringBefore('\n') })
            .replace(Regex("(?i)rp\\.?\\s*[0-9][0-9.,]*"), "")
            .trim(' ', '-', ':', '|').take(80).ifBlank { "$app transaction" }
        val category = when {
            listOf("grab", "gojek", "transport", "parkir", "ojek", "taksi", "toll").any { it in lower } -> "Transportasi"
            listOf("makan", "resto", "restaurant", "food", "kopi", "coffee", "cafe", "warung").any { it in lower } -> "Makanan"
            listOf("shopee", "tokopedia", "belanja", "marketplace", "store").any { it in lower } -> "Belanja"
            listOf("tagihan", "listrik", "internet", "pulsa").any { it in lower } -> "Tagihan"
            else -> "Lainnya"
        }

        scope.launch {
            try {
                val dao = database.transactionDao()
                val duplicate = dao.countMatching(amount, app, merchant, sbn.postTime - 120_000L, sbn.postTime + 120_000L)
                if (duplicate == 0) dao.insert(
                    FinanceTransaction(
                        title = merchant,
                        amount = amount,
                        category = category,
                        type = if (incoming) "INCOME" else "EXPENSE",
                        paymentMethod = app,
                        createdAt = sbn.postTime
                    )
                )
            } catch (e: Exception) {
                Log.e("PocketTrackNotif", "Failed to save notification transaction", e)
            }
        }
    }

    private fun paymentApp(pkg: String): String? {
        val p = pkg.lowercase(Locale.ROOT)
        return when {
            "gopay" in p || "gojek" in p -> "GoPay"
            "shopee" in p -> "ShopeePay"
            "blubybcadigital" in p || ("blu" in p && "bca" in p) -> "blu by BCA"
            "banksaqu" in p || "saqu" in p -> "Bank Saqu"
            "bca" in p || "mybca" in p -> "BCA"
            else -> null
        }
    }

    private fun parseAmount(message: String): Long? {
        val patterns = listOf(Regex("(?i)rp\\.?\\s*([0-9][0-9.,]*)"), Regex("(?i)idr\\s*([0-9][0-9.,]*)"))
        for (pattern in patterns) {
            val raw = pattern.find(message)?.groupValues?.getOrNull(1) ?: continue
            val value = raw.filter(Char::isDigit).toLongOrNull()
            if (value != null && value > 0) return value
        }
        return null
    }
}