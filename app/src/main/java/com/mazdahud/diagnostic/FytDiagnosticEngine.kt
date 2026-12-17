package com.mazdahud.diagnostic

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.RemoteException
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Strictly READ-ONLY diagnostic engine for FYT Android head units (Mazda CX-5 / BNR CANBUS).
 * NEVER invokes write/control commands (no RemoteModuleProxy.cmd(), no MCU writes, no CAN frames).
 */
class FytDiagnosticEngine(private val context: Context) {

    data class DiagnosticResult(
        val timestampIso: String,
        val jsonReport: JSONObject,
        val textReport: String
    )

    private val targetPackages = listOf(
        "com.syu.canbus",
        "com.syu.ms",
        "com.syu.fourcamera2",
        "com.syu.settings",
        "com.syu.carmark",
        "com.syu.carui"
    )

    private val fytPropKeys = listOf(
        "ro.build.fytmanufacturer",
        "ro.fyt.platform",
        "ro.fyt.launcher",
        "sys.fyt.ec_version",
        "sys.fyt.bluetooth_type",
        "persist.syu.camera360",
        "ro.lsec.audio_param",
        "ro.syu.voice_def",
        "ro.sf.lcd_density",
        "sys.lsec.wakeupApp"
    )

    fun runReadOnlyDiagnostic(): DiagnosticResult {
        val ts = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(Date())
        val root = JSONObject()
        root.put("app", "Mazda HUD Diagnostic V0.1")
        root.put("mode", "READ_ONLY")
        root.put("timestamp", ts)

        val sb = StringBuilder()
        sb.appendLine("=== MAZDA HUD DIAGNOSTIC V0.1 (READ-ONLY) ===")
        sb.appendLine("Timestamp: $ts")
        sb.appendLine("Notice: Khong gui bat ky lenh dieu khien nao toi xe.")
        sb.appendLine()

        // 1. Android & Device Info
        val deviceObj = JSONObject().apply {
            put("androidRelease", Build.VERSION.RELEASE)
            put("sdkInt", Build.VERSION.SDK_INT)
            put("manufacturer", Build.MANUFACTURER)
            put("brand", Build.BRAND)
            put("model", Build.MODEL)
            put("device", Build.DEVICE)
            put("board", Build.BOARD)
            put("hardware", Build.HARDWARE)
            put("fingerprint", Build.FINGERPRINT)
            put("supportedAbis", JSONArray(Build.SUPPORTED_ABIS.toList()))
        }
        root.put("device", deviceObj)

        sb.appendLine("[1] THONG TIN ANDROID & PHAN CUNG")
        sb.appendLine("  Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        sb.appendLine("  Device: ${Build.MANUFACTURER} / ${Build.MODEL} (${Build.DEVICE})")
        sb.appendLine("  Hardware/Board: ${Build.HARDWARE} / ${Build.BOARD}")
        sb.appendLine("  Fingerprint: ${Build.FINGERPRINT}")
        sb.appendLine()

        // 2. FYT System Properties (Read-only via reflection, safely catching exceptions)
        val propsObj = JSONObject()
        sb.appendLine("[2] THUOC TINH HE THONG FYT (READ-ONLY)")
        for (key in fytPropKeys) {
            val value = readSystemPropertySafe(key)
            propsObj.put(key, value)
            sb.appendLine("  $key = $value")
        }
        root.put("fytProperties", propsObj)
        sb.appendLine()

        // 3. Target SYU Packages Inspection
        val packagesObj = JSONObject()
        sb.appendLine("[3] KIEM TRA CAC GOI HE THONG SYU")
        for (pkg in targetPackages) {
            val infoObj = inspectPackage(pkg)
            packagesObj.put(pkg, infoObj)
            val installed = infoObj.optBoolean("installed", false)
            if (installed) {
                sb.appendLine("  [OK] $pkg | vName=${infoObj.optString("versionName")} | vCode=${infoObj.optLong("versionCode")}")
                sb.appendLine("       sharedUserId=${infoObj.optString("sharedUserId", "none")} | uid=${infoObj.optInt("uid", -1)}")
                sb.appendLine("       exportedServices=${infoObj.optJSONArray("exportedServices")}")
                sb.appendLine("       exportedActivitiesCount=${infoObj.optInt("exportedActivitiesCount", 0)}")
                sb.appendLine("       certSha256=${infoObj.optString("certSha256", "unavailable")}")
            } else {
                sb.appendLine("  [--] $pkg : Khong tim thay hoac bi chan quyen truy van (${infoObj.optString("error")})")
            }
        }
        root.put("packages", packagesObj)
        sb.appendLine()

        // 4. Read-only ServiceManager & Binder Probe for com.syu.ms
        val ipcObj = JSONObject()
        sb.appendLine("[4] KIEM TRA KET NOI DICH VU FYT / IPC (CHI DOC)")

        val serviceManagerProbe = probeServiceManager(listOf("syu_ms", "com.syu.ms", "ms", "fyt_ms"))
        ipcObj.put("serviceManagerProbe", serviceManagerProbe)
        sb.appendLine("  ServiceManager probe:")
        val smKeys = serviceManagerProbe.keys()
        while (smKeys.hasNext()) {
            val k = smKeys.next()
            sb.appendLine("    $k -> ${serviceManagerProbe.getString(k)}")
        }

        val bindProbe = probeBindServiceReadOnly(
            listOf(
                Intent("com.syu.ms.toolkit").setPackage("com.syu.ms"),
                Intent().setComponent(ComponentName("com.syu.ms", "com.syu.ms.ServiceMs")),
                Intent().setComponent(ComponentName("com.syu.ms", "com.syu.ms.MainService"))
            )
        )
        ipcObj.put("bindServiceProbe", bindProbe)
        sb.appendLine("  bindService probe (read-only connect & immediate unbind):")
        for (i in 0 until bindProbe.length()) {
            val item = bindProbe.getJSONObject(i)
            sb.appendLine("    target=${item.optString("target")} -> status=${item.optString("status")} | detail=${item.optString("detail")}")
        }

        root.put("ipcProbe", ipcObj)
        sb.appendLine()
        sb.appendLine("=== KET THUC CHAN DOAN ===")

        return DiagnosticResult(ts, root, sb.toString())
    }

    private fun readSystemPropertySafe(key: String): String {
        return try {
            val clazz = Class.forName("android.os.SystemProperties")
            val getMethod = clazz.getMethod("get", String::class.java, String::class.java)
            val result = getMethod.invoke(null, key, "<empty>") as? String
            if (result.isNullOrEmpty()) "<empty>" else result
        } catch (e: Throwable) {
            "<error: ${e.javaClass.simpleName}: ${e.message}>"
        }
    }

    @Suppress("DEPRECATION")
    private fun inspectPackage(packageName: String): JSONObject {
        val obj = JSONObject()
        val pm = context.packageManager
        try {
            val flags = PackageManager.GET_SERVICES or
                PackageManager.GET_ACTIVITIES or
                PackageManager.GET_PERMISSIONS or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    PackageManager.GET_SIGNING_CERTIFICATES
                } else {
                    PackageManager.GET_SIGNATURES
                }

            val pi: PackageInfo = pm.getPackageInfo(packageName, flags)
            obj.put("installed", true)
            obj.put("versionName", pi.versionName ?: "unknown")
            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode else pi.versionCode.toLong()
            obj.put("versionCode", vCode)
            obj.put("sharedUserId", pi.sharedUserId ?: "none")
            obj.put("uid", pi.applicationInfo?.uid ?: -1)

            val exportedServices = JSONArray()
            pi.services?.forEach { svc ->
                if (svc.exported) {
                    val perm = svc.permission ?: "none"
                    exportedServices.put("${svc.name} (perm=$perm)")
                }
            }
            obj.put("exportedServices", exportedServices)

            val exportedActCount = pi.activities?.count { it.exported } ?: 0
            obj.put("exportedActivitiesCount", exportedActCount)

            val certHash = extractCertSha256(pi)
            obj.put("certSha256", certHash)
        } catch (e: PackageManager.NameNotFoundException) {
            obj.put("installed", false)
            obj.put("error", "NameNotFoundException")
        } catch (e: SecurityException) {
            obj.put("installed", false)
            obj.put("error", "SecurityException: ${e.message}")
        } catch (e: Throwable) {
            obj.put("installed", false)
            obj.put("error", "${e.javaClass.simpleName}: ${e.message}")
        }
        return obj
    }

    @Suppress("DEPRECATION")
    private fun extractCertSha256(pi: PackageInfo): String {
        return try {
            val sigBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pi.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            } else {
                pi.signatures?.firstOrNull()?.toByteArray()
            }
            if (sigBytes == null) return "unavailable"
            val digest = MessageDigest.getInstance("SHA-256").digest(sigBytes)
            digest.joinToString(":") { "%02X".format(it) }
        } catch (e: Throwable) {
            "error: ${e.javaClass.simpleName}"
        }
    }

    private fun probeServiceManager(names: List<String>): JSONObject {
        val result = JSONObject()
        try {
            val smClass = Class.forName("android.os.ServiceManager")
            val getService = smClass.getMethod("getService", String::class.java)
            for (name in names) {
                try {
                    val binder = getService.invoke(null, name) as? IBinder
                    if (binder != null) {
                        val desc = try {
                            binder.interfaceDescriptor ?: "<null>"
                        } catch (re: RemoteException) {
                            "<RemoteException: ${re.message}>"
                        }
                        result.put(name, "FOUND (alive=${binder.isBinderAlive}, descriptor=$desc)")
                    } else {
                        result.put(name, "NOT_FOUND (null)")
                    }
                } catch (e: Throwable) {
                    result.put(name, "ERROR (${e.javaClass.simpleName}: ${e.message})")
                }
            }
        } catch (e: Throwable) {
            result.put("_serviceManager", "HIDDEN_API_OR_ERROR (${e.javaClass.simpleName}: ${e.message})")
        }
        return result
    }

    private fun probeBindServiceReadOnly(intents: List<Intent>): JSONArray {
        val arr = JSONArray()
        for (intent in intents) {
            val entry = JSONObject()
            val targetLabel = intent.component?.flattenToShortString()
                ?: "${intent.`package`}/${intent.action}"
            entry.put("target", targetLabel)

            val latch = CountDownLatch(1)
            var connectedDescriptor = ""
            var bound = false

            val conn = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                    connectedDescriptor = try {
                        service?.interfaceDescriptor ?: "<null-descriptor>"
                    } catch (re: RemoteException) {
                        "<RemoteException: ${re.message}>"
                    }
                    latch.countDown()
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    latch.countDown()
                }
            }

            try {
                // Bind without AUTO_CREATE first? Using BIND_AUTO_CREATE only probes existing system service.
                bound = context.bindService(intent, conn, Context.BIND_AUTO_CREATE)
                if (!bound) {
                    entry.put("status", "BIND_RETURNED_FALSE")
                    entry.put("detail", "Service khong ton tai, khong exported, hoac tu choi bind.")
                } else {
                    val ok = latch.await(1500, TimeUnit.MILLISECONDS)
                    if (ok && connectedDescriptor.isNotEmpty()) {
                        entry.put("status", "CONNECTED_READONLY")
                        entry.put("detail", "interfaceDescriptor=$connectedDescriptor")
                    } else {
                        entry.put("status", "BOUND_TIMEOUT")
                        entry.put("detail", "bindService=true nhung khong nhan callback trong 1.5s.")
                    }
                }
            } catch (se: SecurityException) {
                entry.put("status", "SECURITY_EXCEPTION")
                entry.put("detail", "${se.message}")
            } catch (e: Throwable) {
                entry.put("status", "EXCEPTION_${e.javaClass.simpleName}")
                entry.put("detail", "${e.message}")
            } finally {
                if (bound) {
                    try {
                        context.unbindService(conn)
                    } catch (_: Throwable) {
                    }
                }
            }
            arr.put(entry)
        }
        return arr
    }
}
