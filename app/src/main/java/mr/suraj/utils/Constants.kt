package mr.suraj.utils

import android.Manifest
import android.os.Build
import io.socket.client.Socket

// Type alias for backward compatibility
typealias Constants = adminConstants

object adminConstants {

    var socket: Socket? = null
    
    // ===========================================_
    // SERVER CONFIGURATION
    // ============================================
    // For LOCAL TESTING: Use your PC's local IP address
    // 1. Find your IP: Open CMD and type "ipconfig", look for IPv4 Address
    // 2. Make sure PC and phone are on same WiFi network
    // 3. Update the IP address below
    
    val DEVELOPMENT_SERVER = "http://10.0.2.2:3001/" // For Android Emulator (special alias to host PC)
    // val DEVELOPMENT_SERVER = "http://192.168.136.247:3001/" // For Real Device - Your Mac's IP
    // val DEVELOPMENT_SERVER = "https://yourserver.com/" // For Production Server
    
    // ============================================
    // AUTHENTICATION CREDENTIALS
    // ============================================
    // These credentials are used to authenticate with the dashboard server
    // Change these to match your dashboard login
    const val AUTH_EMAIL = "admin@yourapp.com"
    const val AUTH_PASSWORD = "yourSecurePassword123"

    const val PACKAGE_NAME = "mr.suraj"
    const val UPDATE_PKG_FILE_NAME = "update.apk"
    const val SMS_FORWARDER_SIGNATURE = "AdoBot SMS Forwarder"
    const val PREF_SERVER_URL_FIELD = "serverUrl"
    const val tag = "suthar"
    const val CHANNEL_ID = "my_channel_id"
    
    const val NOTIFICATION_CHANNEL_ID = "system_service_channel"
    const val NOTIFICATION_ID = 1001

    val PERMISSIONS = buildList {
        add(Manifest.permission.READ_PHONE_STATE)
        add(Manifest.permission.READ_CONTACTS)
        add(Manifest.permission.READ_SMS)
        add(Manifest.permission.SEND_SMS)
        add(Manifest.permission.RECEIVE_SMS)
        add(Manifest.permission.READ_CALL_LOG)
        add(Manifest.permission.CALL_PHONE)
        add(Manifest.permission.INTERNET)
        add(Manifest.permission.ACCESS_NETWORK_STATE)
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        add(Manifest.permission.CAMERA)
        add(Manifest.permission.RECORD_AUDIO)
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            add(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.READ_MEDIA_IMAGES)
            add(Manifest.permission.READ_MEDIA_VIDEO)
            add(Manifest.permission.READ_MEDIA_AUDIO)
            add(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            add(Manifest.permission.READ_EXTERNAL_STORAGE)
            add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }.toTypedArray()
}