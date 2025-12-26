package mr.suraj.utils

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

object NotificationStorage {
    private const val TAG = "NotificationStorage"
    private const val FOLDER_NAME = "notifications"
    private const val MAX_FILE_SIZE = 5 * 1024 * 1024 // 5MB per file
    
    private fun getStorageDir(context: Context): File {
        val dir = File(context.filesDir, FOLDER_NAME)
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }
    
    private fun getFileName(date: Date = Date()): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return "notifications_${sdf.format(date)}.json"
    }
    
    fun saveNotification(context: Context, notificationData: JSONObject) {
        try {
            val storageDir = getStorageDir(context)
            val file = File(storageDir, getFileName())
            
            // Read existing data
            val existingData = if (file.exists()) {
                JSONArray(file.readText())
            } else {
                JSONArray()
            }
            
            // Add timestamp if not present
            if (!notificationData.has("timestamp")) {
                notificationData.put("timestamp", System.currentTimeMillis())
            }
            
            // Add new entry
            existingData.put(notificationData)
            
            // Check file size and rotate if needed
            if (file.length() > MAX_FILE_SIZE) {
                rotateFile(context, file)
            }
            
            // Write back
            file.writeText(existingData.toString())
            
        } catch (e: Exception) {
            Log.e(TAG, "Error saving notification: ${e.message}")
        }
    }
    
    private fun rotateFile(context: Context, file: File) {
        try {
            val timestamp = SimpleDateFormat("HHmmss", Locale.US).format(Date())
            val newName = file.nameWithoutExtension + "_$timestamp.json"
            file.renameTo(File(file.parent, newName))
        } catch (e: Exception) {
            Log.e(TAG, "Error rotating file: ${e.message}")
        }
    }
    
    fun getNotifications(context: Context, startDate: String? = null, endDate: String? = null): JSONArray {
        val result = JSONArray()
        try {
            val storageDir = getStorageDir(context)
            val files = storageDir.listFiles()?.filter { it.name.startsWith("notifications_") } ?: emptyList()
            
            files.forEach { file ->
                try {
                    val fileData = JSONArray(file.readText())
                    for (i in 0 until fileData.length()) {
                        val entry = fileData.getJSONObject(i)
                        
                        // Filter by date if specified
                        if (startDate != null || endDate != null) {
                            val timestamp = entry.optLong("timestamp", 0)
                            if (timestamp > 0) {
                                val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                                val entryDate = sdf.format(Date(timestamp))
                                
                                if (startDate != null && entryDate < startDate) continue
                                if (endDate != null && entryDate > endDate) continue
                            }
                        }
                        
                        result.put(entry)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error reading file ${file.name}: ${e.message}")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error getting notifications: ${e.message}")
        }
        return result
    }
    
    fun getStorageInfo(context: Context): JSONObject {
        val info = JSONObject()
        try {
            val storageDir = getStorageDir(context)
            val files = storageDir.listFiles()?.filter { it.name.startsWith("notifications_") } ?: emptyList()
            
            var totalSize = 0L
            var totalEntries = 0
            val dateRange = mutableListOf<String>()
            
            files.forEach { file ->
                totalSize += file.length()
                try {
                    val fileData = JSONArray(file.readText())
                    totalEntries += fileData.length()
                    
                    // Extract date from filename
                    val dateMatch = Regex("notifications_(\\d{4}-\\d{2}-\\d{2})").find(file.name)
                    dateMatch?.groupValues?.get(1)?.let { dateRange.add(it) }
                } catch (e: Exception) {
                    Log.e(TAG, "Error reading file for info: ${e.message}")
                }
            }
            
            info.put("totalFiles", files.size)
            info.put("totalSize", totalSize)
            info.put("totalEntries", totalEntries)
            info.put("dateRange", JSONArray(dateRange.sorted()))
            
        } catch (e: Exception) {
            Log.e(TAG, "Error getting storage info: ${e.message}")
        }
        return info
    }
    
    fun clearNotifications(context: Context, beforeDate: String? = null): Boolean {
        return try {
            val storageDir = getStorageDir(context)
            val files = storageDir.listFiles()?.filter { it.name.startsWith("notifications_") } ?: emptyList()
            
            files.forEach { file ->
                if (beforeDate != null) {
                    // Extract date from filename and compare
                    val dateMatch = Regex("notifications_(\\d{4}-\\d{2}-\\d{2})").find(file.name)
                    val fileDate = dateMatch?.groupValues?.get(1)
                    if (fileDate != null && fileDate < beforeDate) {
                        file.delete()
                    }
                } else {
                    // Delete all
                    file.delete()
                }
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "Error clearing notifications: ${e.message}")
            false
        }
    }
    
    fun deleteDate(context: Context, date: String): Boolean {
        return try {
            val storageDir = getStorageDir(context)
            val fileName = "notifications_$date.json"
            val file = File(storageDir, fileName)
            if (file.exists()) {
                file.delete()
            } else {
                true
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error deleting date: ${e.message}")
            false
        }
    }
}
