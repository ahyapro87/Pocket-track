package com.pockettrack.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LocalHospital
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Restaurant
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val Ink = Color(0xFF20212A)
private val Muted = Color(0xFF777987)
private val Accent = Color(0xFF6750A4)
private val Palette = listOf(Color(0xFF6750A4), Color(0xFF3D8B83), Color(0xFFE3A34B), Color(0xFF6087C5), Color(0xFFCE7187), Color(0xFF92939D))

data class Tx(val time: Long, val type: String, val amount: Long, val note: String, val source: String, val category: String)

@OptIn(ExperimentalMaterial3Api::class)
class MainActivity : ComponentActivity() {
    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? -> uri?.let { exportCsv(it) } }

    private fun exportCsv(uri: Uri) {
        val rows = JSONArray(getSharedPreferences("pockettrack", MODE_PRIVATE).getString("transactions", "[]"))
        contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { w ->
            w.write("Tanggal,Jenis,Kategori,Nominal,Keterangan,Sumber\n")
            for (i in 0 until rows.length()) {
                val o = rows.getJSONObject(i)
                fun esc(s: String) = "\"" + s.replace("\"", "\"\"").replace("\n", " ") + "\""
                w.write("${esc(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(o.optLong("time"))))},${esc(o.optString("type"))},${esc(o.optString("category"))},${o.optLong("amount")},${esc(o.optString("note"))},${esc(o.optString("source"))}\n")
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialPrefs = getSharedPreferences("pockettrack", MODE_PRIVATE)
        if (!initialPrefs.contains("balance")) {
            val saved = JSONArray(initialPrefs.getString("transactions", "[]"))
            var openingBalance = 0L
            for (i in 0 until saved.length()) {
                val item = saved.optJSONObject(i) ?: continue
                val note = item.optString("note")
                val idrMatch = Regex("""(?i)IDR\s*([0-9][0-9.,]*)""").find(note)
                if (idrMatch != null) {
                    val raw = idrMatch.groupValues[1]
                    val dot = raw.lastIndexOf('.')
                    val comma = raw.lastIndexOf(',')
                    val decimal = when {
                        dot >= 0 && comma >= 0 -> if (dot > comma) '.' else ','
                        dot >= 0 && raw.substring(dot + 1).length == 2 && raw.indexOf('.') == dot -> '.'
                        comma >= 0 && raw.substring(comma + 1).length == 2 && raw.indexOf(',') == comma -> ','
                        else -> null
                    }
                    val integerPart = if (decimal != null) raw.substringBeforeLast(decimal) else raw
                    integerPart.filter { it.isDigit() }.toLongOrNull()?.let { item.put("amount", it) }
                }
                val amount = item.optLong("amount")
                openingBalance += if (item.optString("type") == "Pemasukan") amount else -amount
            }
            initialPrefs.edit().putString("transactions", saved.toString()).putLong("balance", openingBalance).apply()
        }
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Accent, background = Color(0xFFF7F7FA), surface = Color.White)) {
                var refresh by remember { mutableIntStateOf(0) }
                var tab by remember { mutableIntStateOf(0) }
                var showManual by remember { mutableStateOf(false) }
                var manualType by remember { mutableStateOf("Pengeluaran") }
                var manualAmount by remember { mutableStateOf("") }
                var manualCategory by remember { mutableStateOf("Lainnya") }
                var manualNote by remember { mutableStateOf("") }
                val prefs = getSharedPreferences("pockettrack", MODE_PRIVATE)
                val rows = remember(refresh) {
                    val a = JSONArray(prefs.getString("transactions", "[]"))
                    (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let {
                        Tx(it.optLong("time"), it.optString("type"), it.optLong("amount"), it.optString("note"), it.optString("source"), it.optString("category", "Lainnya"))
                    } }.reversed()
                }
                val balance = prefs.getLong("balance", 0L)
                val now = Calendar.getInstance()
                val monthExpense = rows.filter { it.type == "Pengeluaran" && sameMonth(it.time, now) }.sumOf { it.amount }
                val categoryTotals = rows.filter { it.type == "Pengeluaran" && sameMonth(it.time, now) }.groupBy { it.category.ifBlank { "Lainnya" } }.mapValues { e -> e.value.sumOf { it.amount } }.toList().sortedByDescending { it.second }
                val money: (Long) -> String = { "Rp " + "%,d".format(Locale.US, it).replace(',', '.') }

                Scaffold(bottomBar = {
                    NavigationBar(containerColor = Color.White, tonalElevation = 4.dp) {
                        val navIcons = listOf(Icons.Outlined.Home, Icons.Outlined.ReceiptLong, Icons.Outlined.Settings)
                        listOf("Beranda", "Transaksi", "Pengaturan").forEachIndexed { index, label ->
                            NavigationBarItem(
                                selected = tab == index,
                                onClick = { tab = index },
                                icon = { Icon(navIcons[index], contentDescription = label) },
                                label = { Text(label) },
                                alwaysShowLabel = true
                            )
                        }
                    }
                }) { padding ->
                    Column(Modifier.fillMaxSize().padding(padding).background(Color(0xFFF7F7FA)).padding(horizontal = 18.dp)) {
                        Spacer(Modifier.height(18.dp))
                        Text("PocketTrack", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Ink)
                        Text(when(tab) { 0 -> "Ringkasan keuanganmu"; 1 -> "Semua aktivitas transaksi"; else -> "Kelola aplikasi dan data" }, color = Muted)
                        Spacer(Modifier.height(18.dp))
                        when (tab) {
                            0 -> {
                                Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Ink), modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(20.dp)) {
                                        Text("Saldo saat ini", color = Color(0xFFD0CDE0))
                                        Spacer(Modifier.height(8.dp))
                                        Text(money(balance), color = Color.White, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.height(18.dp))
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Button(onClick = { manualType = "Pemasukan"; showManual = true }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3D8B83))) { Text("+ Tambah saldo") }
                                            OutlinedButton(onClick = { manualType = "Pengeluaran"; showManual = true }, modifier = Modifier.weight(1f), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) { Text("− Kurangi") }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(18.dp)) {
                                        Text("Pengeluaran bulan ini", color = Muted)
                                        Text(money(monthExpense), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, color = Ink)
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(18.dp)) {
                                        Text("Pengeluaran berdasarkan kategori", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        if (categoryTotals.isEmpty()) Text("Belum ada data pengeluaran bulan ini.", color = Muted, modifier = Modifier.padding(top = 14.dp))
                                        else {
                                            Spacer(Modifier.height(12.dp))
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                                Canvas(Modifier.size(132.dp)) {
                                                    var start = -90f
                                                    categoryTotals.forEachIndexed { i, item ->
                                                        val sweep = item.second.toFloat() / monthExpense.coerceAtLeast(1L).toFloat() * 360f
                                                        drawArc(Palette[i % Palette.size], start, sweep, true)
                                                        start += sweep
                                                    }
                                                }
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    categoryTotals.take(6).forEachIndexed { i, item ->
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            Box(Modifier.size(9.dp).background(Palette[i % Palette.size], CircleShape))
                                                            Spacer(Modifier.width(7.dp))
                                                            Column(Modifier.weight(1f)) {
                                                                Text(item.first, style = MaterialTheme.typography.bodySmall, color = Ink)
                                                                Text(money(item.second), style = MaterialTheme.typography.labelSmall, color = Muted)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                Spacer(Modifier.height(14.dp))
                                Text("Transaksi terbaru", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                rows.take(3).forEach { tx -> TransactionRow(tx, money) }
                            }
                            1 -> {
                                LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    item { Spacer(Modifier.height(4.dp)) }
                                    items(rows) { TransactionRow(it, money) }
                                }
                            }
                            else -> {
                                Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Text("Akses & data", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        Button(onClick = { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }, modifier = Modifier.fillMaxWidth()) { Text("Atur akses notifikasi") }
                                        OutlinedButton(onClick = { exportLauncher.launch("PocketTrack-Rekap.csv") }, modifier = Modifier.fillMaxWidth()) { Text("Ekspor rekap Excel / CSV") }
                                        OutlinedButton(onClick = { refresh++ }, modifier = Modifier.fillMaxWidth()) { Text("Muat ulang transaksi") }
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                Text("Aplikasi membaca notifikasi untuk mendeteksi transaksi. Periksa kembali nominal dan kategori sebelum menjadikannya catatan final.", color = Muted, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                if (showManual) {
                    AlertDialog(onDismissRequest = { showManual = false }, title = { Text(if (manualType == "Pemasukan") "Tambah saldo" else "Kurangi saldo") }, text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(value = manualAmount, onValueChange = { manualAmount = it.filter(Char::isDigit) }, label = { Text("Nominal (Rp)") }, singleLine = true)
                            OutlinedTextField(value = manualNote, onValueChange = { manualNote = it }, label = { Text("Keterangan") }, singleLine = true)
                            if (manualType == "Pengeluaran") {
                                var expanded by remember { mutableStateOf(false) }
                                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
                                    OutlinedTextField(value = manualCategory, onValueChange = {}, readOnly = true, label = { Text("Kategori") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) }, modifier = Modifier.menuAnchor().fillMaxWidth())
                                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                        listOf("Makanan", "Transportasi", "Belanja", "Tagihan", "Kesehatan", "Hiburan", "Transfer", "Lainnya").forEach { c ->
                                            DropdownMenuItem(text = { Text(c) }, onClick = { manualCategory = c; expanded = false })
                                        }
                                    }
                                }
                            }
                        }
                    }, confirmButton = {
                        TextButton(onClick = {
                            val amount = manualAmount.toLongOrNull()
                            if (amount != null && amount > 0) {
                                val all = JSONArray(prefs.getString("transactions", "[]"))
                                all.put(JSONObject().apply {
                                    put("key", "manual:${System.currentTimeMillis()}")
                                    put("time", System.currentTimeMillis())
                                    put("type", manualType)
                                    put("amount", amount)
                                    put("note", manualNote.ifBlank { "Penyesuaian saldo manual" })
                                    put("source", "Manual")
                                    put("category", if (manualType == "Pemasukan") "Pemasukan" else manualCategory)
                                })
                                val next = if (manualType == "Pemasukan") balance + amount else balance - amount
                                prefs.edit().putLong("balance", next).putString("transactions", all.toString()).apply()
                                refresh++
                                manualAmount = ""; manualNote = ""; showManual = false
                            }
                        }) { Text("Simpan") }
                    }, dismissButton = { TextButton(onClick = { showManual = false }) { Text("Batal") } })
                }
            }
        }
    }

    private fun sameMonth(time: Long, now: Calendar): Boolean {
        val c = Calendar.getInstance().apply { timeInMillis = time }
        return c.get(Calendar.YEAR) == now.get(Calendar.YEAR) && c.get(Calendar.MONTH) == now.get(Calendar.MONTH)
    }
}

@Composable
private fun TransactionRow(tx: Tx, money: (Long) -> String) {
    ListItem(
        headlineContent = { Text("${money(tx.amount)} · ${tx.type}", fontWeight = FontWeight.SemiBold) },
        supportingContent = { Text("${tx.category}  •  ${tx.note}\n${SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("id")).format(Date(tx.time))}", maxLines = 3) },
        leadingContent = {
            val tint = if (tx.type == "Pemasukan") Color(0xFF287B67) else Color(0xFFB84D62)
            val bg = if (tx.type == "Pemasukan") Color(0xFFE5F3EF) else Color(0xFFFBECEF)
            val categoryIcon = when (tx.category) {
                "Makanan" -> Icons.Outlined.Restaurant
                "Transportasi" -> Icons.Outlined.DirectionsCar
                "Belanja" -> Icons.Outlined.ShoppingBag
                "Tagihan" -> Icons.Outlined.ReceiptLong
                "Kesehatan" -> Icons.Outlined.LocalHospital
                "Hiburan" -> Icons.Outlined.Movie
                "Transfer" -> Icons.Outlined.SwapHoriz
                "Pemasukan" -> Icons.Outlined.AccountBalanceWallet
                else -> Icons.Outlined.Category
            }
            Box(Modifier.size(42.dp).background(bg, CircleShape), contentAlignment = Alignment.Center) {
                Icon(categoryIcon, contentDescription = tx.category, tint = tint, modifier = Modifier.size(21.dp))
            }
        }
    )
    HorizontalDivider(color = Color(0xFFE9E9EE))
}
