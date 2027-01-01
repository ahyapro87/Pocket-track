package com.pockettrack.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Tx(val time: Long, val type: String, val amount: Long, val note: String, val source: String)

class MainActivity : ComponentActivity() {
    private val exportLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? -> uri?.let { exportCsv(it) } }
    private fun exportCsv(uri: Uri) {
        val rows = JSONArray(getSharedPreferences("pockettrack", MODE_PRIVATE).getString("transactions", "[]"))
        contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { w ->
            w.write("Tanggal,Jenis,Nominal,Keterangan,Sumber\n")
            for (i in 0 until rows.length()) {
                val o = rows.getJSONObject(i)
                fun esc(s: String) = "\"" + s.replace("\"", "\"\"").replace("\n", " ") + "\""
                w.write("${esc(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(o.optLong("time"))))},${esc(o.optString("type"))},${o.optLong("amount")},${esc(o.optString("note"))},${esc(o.optString("source"))}\n")
            }
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var refresh by remember { mutableIntStateOf(0) }
                val rows = remember(refresh) {
                    val a = JSONArray(getSharedPreferences("pockettrack", MODE_PRIVATE).getString("transactions", "[]"))
                    (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { Tx(it.optLong("time"), it.optString("type"), it.optLong("amount"), it.optString("note"), it.optString("source")) } }.reversed()
                }
                val expense = rows.filter { it.type == "Pengeluaran" }.sumOf { it.amount }
                val income = rows.filter { it.type == "Pemasukan" }.sumOf { it.amount }
                Column(Modifier.fillMaxSize().padding(20.dp)) {
                    Text("PocketTrack", style = MaterialTheme.typography.headlineLarge)
                    Text("Pencatatan transaksi otomatis dari notifikasi")
                    Spacer(Modifier.height(16.dp))
                    Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
                        Text("Pengeluaran: Rp ${"%,d".format(expense)}")
                        Text("Pemasukan: Rp ${"%,d".format(income)}")
                    } }
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }, modifier = Modifier.fillMaxWidth()) { Text("Aktifkan akses notifikasi") }
                    OutlinedButton(onClick = { exportLauncher.launch("PocketTrack-Rekap.csv") }, modifier = Modifier.fillMaxWidth()) { Text("Ekspor rekap Excel / CSV") }
                    OutlinedButton(onClick = { refresh++ }, modifier = Modifier.fillMaxWidth()) { Text("Muat ulang transaksi") }
                    Spacer(Modifier.height(12.dp))
                    Text("Riwayat transaksi", style = MaterialTheme.typography.titleLarge)
                    LazyColumn { items(rows) { tx ->
                        ListItem(headlineContent = { Text("Rp ${"%,d".format(tx.amount)} • ${tx.type}") }, supportingContent = { Text("${tx.note}\n${SimpleDateFormat("dd MMM yyyy HH:mm", Locale("id")).format(Date(tx.time))}") })
                        HorizontalDivider()
                    } }
                }
            }
        }
    }
}
