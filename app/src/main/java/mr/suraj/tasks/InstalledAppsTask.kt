package mr.suraj.tasks

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.util.Base64
import android.util.Log
import io.socket.client.Socket
import mr.suraj.utils.Constants
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class InstalledAppsTask(private val ctx: Context, private val socket: Socket) : BaseTask(ctx) {

    suspend fun execute() = withContext(Dispatchers.IO) {
        try {
            val apps = getInstalledApps()
            uploadAppsInBatches(apps)
        } catch (e: Exception) {
            Log.e(Constants.tag, "Error getting installed apps: ${e.message}")
            sendError(e.message ?: "Unknown error")
        }
    }

    private fun getInstalledApps(): JSONArray {
        val packageManager = ctx.packageManager
        val packages = packageManager.getInstalledApplications(PackageManager.GET_META_DATA)
        val appsArray = JSONArray()

        packages.sortedBy { it.loadLabel(packageManager).toString() }.forEach { app ->
            try {
                val appInfo = JSONObject().apply {
                    put("name", app.loadLabel(packageManager).toString())
                    put("packageName", app.packageName)
                    put("versionName", try {
                        packageManager.getPackageInfo(app.packageName, 0).versionName
                    } catch (e: Exception) {
                        "Unknown"
                    })
                    put("versionCode", try {
                        val packageInfo = packageManager.getPackageInfo(app.packageName, 0)
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                            packageInfo.longVersionCode
                        } else {
                            @Suppress("DEPRECATION")
                            packageInfo.versionCode
                        }
                    } catch (e: Exception) {
                        0
                    })
                    put("isSystemApp", (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0)
                    put("enabled", app.enabled)
                    put("installTime", try {
                        packageManager.getPackageInfo(app.packageName, 0).firstInstallTime
                    } catch (e: Exception) {
                        0L
                    })
                    put("updateTime", try {
                        packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime
                    } catch (e: Exception) {
                        0L
                    })
                    
                    // Get app icon as base64 (small size, reduced quality)
                    try {
                        val icon = app.loadIcon(packageManager)
                        // Resize to 48x48 to reduce payload size
                        val bitmap = android.graphics.Bitmap.createBitmap(
                            48,
                            48,
                            android.graphics.Bitmap.Config.ARGB_8888
                        )
                        val canvas = android.graphics.Canvas(bitmap)
                        icon.setBounds(0, 0, 48, 48)
                        icon.draw(canvas)
                        
                        val baos = ByteArrayOutputStream()
                        // Use JPEG with lower quality for smaller size
                        bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 60, baos)
                        val iconBase64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                        put("icon", iconBase64)
                        bitmap.recycle() // Free memory immediately
                    } catch (e: Exception) {
                        put("icon", "")
                    }
                }
                appsArray.put(appInfo)
            } catch (e: Exception) {
                Log.e(Constants.tag, "Error processing app ${app.packageName}: ${e.message}")
            }
        }

        return appsArray
    }

    private fun uploadAppsInBatches(apps: JSONArray) {
        val batchSize = 20 // Send 20 apps at a time
        val totalApps = apps.length()
        val totalBatches = (totalApps + batchSize - 1) / batchSize

        for (batchIndex in 0 until totalBatches) {
            val startIndex = batchIndex * batchSize
            val endIndex = minOf(startIndex + batchSize, totalApps)
            val batch = JSONArray()

            for (i in startIndex until endIndex) {
                batch.put(apps.get(i))
            }

            val data = JSONObject().apply {
                put("dataType", "installedApps")
                put("batch", batch)
                put("batchIndex", batchIndex)
                put("totalBatches", totalBatches)
                put("totalApps", totalApps)
                put("isComplete", batchIndex == totalBatches - 1)
            }

            socket.emit("usrData", data)
            Log.d(Constants.tag, "Apps batch ${batchIndex + 1}/$totalBatches sent: ${batch.length()} apps")

            // Small delay between batches to prevent overwhelming the connection
            if (batchIndex < totalBatches - 1) {
                Thread.sleep(300)
            }
        }
    }

    private fun uploadApps(apps: JSONArray) {
        val data = JSONObject().apply {
            put("dataType", "installedApps")
            put("totalApps", apps.length())
            put("apps", apps)
            put("timestamp", System.currentTimeMillis())
        }

        socket.emit("usrData", data)
        Log.d(Constants.tag, "Installed apps sent: ${apps.length()} apps")
    }

    private fun sendError(message: String) {
        val data = JSONObject().apply {
            put("dataType", "installedApps")
            put("error", message)
        }
        socket.emit("usrData", data)
    }
}
