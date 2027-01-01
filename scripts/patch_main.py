import pathlib, sys
p = pathlib.Path(sys.argv[1])
s = p.read_text(encoding="utf-8")
s = s.replace(
    "import androidx.activity.compose.setContent",
    "import androidx.activity.compose.setContent\nimport androidx.activity.compose.rememberLauncherForActivityResult\nimport androidx.activity.result.contract.ActivityResultContracts"
)
s = s.replace(
    "import androidx.compose.ui.graphics.Color",
    "import androidx.compose.ui.graphics.Color\nimport androidx.compose.ui.platform.LocalContext"
)
needle = '    var showAddDialog by remember { mutableStateOf(false) }'
replacement = needle + '''
    val context = LocalContext.current
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { writer ->
                    writer.write("\\uFEFFTanggal;Jenis;Keterangan;Nominal (Rp);Kategori;Metode Pembayaran\\n")
                    transactions.forEach { tx ->
                        fun cell(value: String) = "\\\"" + value.replace("\\\"", "\\\"\\\"") + "\\\""
                        val date = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale("id", "ID"))
                            .format(Date(tx.createdAt))
                        val type = if (tx.type == "INCOME") "Pemasukan" else "Pengeluaran"
                        writer.write(listOf(date, type, cell(tx.title), tx.amount.toString(), cell(tx.category), cell(tx.paymentMethod)).joinToString(";"))
                        writer.write("\\n")
                    }
                }
            }
        }
    }'''
if needle not in s:
    raise SystemExit("Could not locate export state insertion point")
s = s.replace(needle, replacement, 1)
needle2 = '''                    Text(
                        "${transactions.size} transaksi",
                        color = Color(0xFF71818A),
                        style = MaterialTheme.typography.labelMedium
                    )'''
replacement2 = '''                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "${transactions.size} transaksi",
                            color = Color(0xFF71818A),
                            style = MaterialTheme.typography.labelMedium
                        )
                        OutlinedButton(
                            onClick = { exportLauncher.launch("PocketTrack-rekap.csv") },
                            enabled = transactions.isNotEmpty()
                        ) { Text("Ekspor") }
                    }'''
if needle2 not in s:
    raise SystemExit("Could not locate export button insertion point")
s = s.replace(needle2, replacement2, 1)
p.write_text(s, encoding="utf-8")
