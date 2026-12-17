package com.mazdahud.diagnostic

import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var btnRunDiag: Button
    private lateinit var btnExportLogs: Button
    private lateinit var btnShareLog: Button
    private lateinit var tvStatus: TextView
    private lateinit var tvLogOutput: TextView

    private val executor = Executors.newSingleThreadExecutor()
    private var lastResult: FytDiagnosticEngine.DiagnosticResult? = null
    private var lastTxtFile: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        btnRunDiag = findViewById(R.id.btnRunDiag)
        btnExportLogs = findViewById(R.id.btnExportLogs)
        btnShareLog = findViewById(R.id.btnShareLog)
        tvStatus = findViewById(R.id.tvStatus)
        tvLogOutput = findViewById(R.id.tvLogOutput)

        btnRunDiag.setOnClickListener { runDiagnostic() }
        btnExportLogs.setOnClickListener { exportLogs() }
        btnShareLog.setOnClickListener { shareLastLog() }
    }

    private fun runDiagnostic() {
        btnRunDiag.isEnabled = false
        tvStatus.text = "Dang chay chan doan (CHI DOC)..."
        executor.execute {
            val engine = FytDiagnosticEngine(applicationContext)
            val result = engine.runReadOnlyDiagnostic()
            runOnUiThread {
                lastResult = result
                tvLogOutput.text = result.textReport
                tvStatus.text = "Hoan tat chan doan (CHI DOC). Bam 'Luu TXT + JSON' de xuat file."
                btnRunDiag.isEnabled = true
                btnExportLogs.isEnabled = true
            }
        }
    }

    private fun exportLogs() {
        val result = lastResult ?: return
        try {
            val baseDir = getExternalFilesDir(null) ?: cacheDir
            val reportDir = File(baseDir, "reports")
            if (!reportDir.exists()) reportDir.mkdirs()

            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val txtFile = File(reportDir, "mazda_hud_diag_$stamp.txt")
            val jsonFile = File(reportDir, "mazda_hud_diag_$stamp.json")

            txtFile.writeText(result.textReport, Charsets.UTF_8)
            jsonFile.writeText(result.jsonReport.toString(2), Charsets.UTF_8)

            lastTxtFile = txtFile
            btnShareLog.isEnabled = true
            tvStatus.text = "Da luu:
${txtFile.absolutePath}
${jsonFile.absolutePath}"
        } catch (e: Throwable) {
            tvStatus.text = "Loi luu file: ${e.javaClass.simpleName}: ${e.message}"
        }
    }

    private fun shareLastLog() {
        val file = lastTxtFile ?: return
        try {
            val uri = FileProvider.getUriForFile(
                this,
                "${packageName}.fileprovider",
                file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Mazda HUD Diagnostic V0.1 Report")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, "Chia se / Sao chep bao cao"))
        } catch (e: Throwable) {
            tvStatus.text = "Khong mo duoc Chia se (${e.message}). Hay copy truc tiep file tu: ${file.absolutePath}"
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdown()
    }
}
