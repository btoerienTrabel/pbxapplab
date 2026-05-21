package com.pbxapplab

import android.Manifest
import android.content.pm.PackageManager
import android.telephony.TelephonyManager
import android.telephony.TelephonyCallback
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.facebook.react.bridge.*
import com.facebook.react.modules.core.DeviceEventManagerModule
import android.provider.CallLog
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.content.Intent
import android.os.Handler
import android.os.Looper

class CallDetectionModule(reactContext: ReactApplicationContext) :
    ReactContextBaseJavaModule(reactContext) {

    private var telephonyManager: TelephonyManager? = null
    private var phoneStateReceiver: BroadcastReceiver? = null
    
    // Track last event to deduplicate and cache incoming number
    private var lastState: String = "IDLE"
    private var lastNumber: String = ""
    private var cachedIncomingNumber: String = ""  // Cache for incoming call number

    // ── Legacy (API < 31) ──────────────────────────────────────────
    private var phoneStateListener: android.telephony.PhoneStateListener? = null

    // ── BroadcastReceiver for PHONE_STATE intent ────────────────────
    inner class PhoneStateReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == "android.intent.action.PHONE_STATE") {
                val state = intent.getStringExtra("state") ?: return
                var phoneNumber = intent.getStringExtra("incoming_number") ?: ""
                
                android.util.Log.d("CallDetection", "PHONE_STATE broadcast: state=$state, number='$phoneNumber'")
                
                val mappedState = when (state) {
                    "RINGING" -> "RINGING"
                    "OFFHOOK" -> "OFFHOOK"
                    "IDLE" -> "IDLE"
                    else -> "UNKNOWN"
                }
                
                // Cache number when we first see it in RINGING state
                if (mappedState == "RINGING" && phoneNumber.isNotEmpty() && cachedIncomingNumber.isEmpty()) {
                    cachedIncomingNumber = phoneNumber
                    android.util.Log.d("CallDetection", "Cached incoming number: '$phoneNumber'")
                }
                
                // Use cached number for RINGING states
                if (mappedState == "RINGING" && phoneNumber.isEmpty() && cachedIncomingNumber.isNotEmpty()) {
                    phoneNumber = cachedIncomingNumber
                    android.util.Log.d("CallDetection", "Using cached number: '$phoneNumber'")
                }
                
                // Clear cache on IDLE
                if (mappedState == "IDLE") {
                    cachedIncomingNumber = ""
                }
                
                // Skip emitting RINGING/OFFHOOK with empty numbers
                if ((mappedState == "RINGING" || mappedState == "OFFHOOK") && phoneNumber.isEmpty()) {
                    android.util.Log.d("CallDetection", "Skipping $mappedState with empty number")
                    return
                }
                
                // Deduplicate: only emit if state OR number meaningfully changed
                val hasChanged = mappedState != lastState || phoneNumber != lastNumber
                
                if (hasChanged) {
                    android.util.Log.d("CallDetection", "Emitting: $mappedState / '$phoneNumber' (was: $lastState / '$lastNumber')")
                    lastState = mappedState
                    lastNumber = phoneNumber
                    
                    val eventData = Arguments.createMap().apply {
                        putString("state", mappedState)
                        putString("number", phoneNumber)
                    }
                    sendEvent("CallStateChanged", eventData)
                } else {
                    android.util.Log.d("CallDetection", "Duplicate ignored: $mappedState / '$phoneNumber'")
                }
            }
        }
    }

    // ── Get caller number from Call Log (Android 12+) ────────────────
    private fun getLastCallNumber(): String? {
        val context = reactApplicationContext
        
        // Check both permissions
        val hasReadCallLog = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
        val hasReadPhoneState = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        
        android.util.Log.d("CallDetection", "Permission check - READ_CALL_LOG: $hasReadCallLog, READ_PHONE_STATE: $hasReadPhoneState")
        
        if (!hasReadCallLog) {
            android.util.Log.e("CallDetection", "READ_CALL_LOG permission not granted - cannot query call log")
            return null
        }

        try {
            val projection = arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE)
            // Query without filter first to see what's available
            val cursor = context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                null,  // No filter initially
                null,
                "${CallLog.Calls.DATE} DESC LIMIT 1"
            )

            android.util.Log.d("CallDetection", "Call log query executed, cursor: ${cursor != null}")
            
            cursor?.use {
                android.util.Log.d("CallDetection", "Cursor count: ${it.count}")
                if (it.moveToFirst()) {
                    val number = it.getString(it.getColumnIndexOrThrow(CallLog.Calls.NUMBER))
                    val type = it.getInt(it.getColumnIndexOrThrow(CallLog.Calls.TYPE))
                    android.util.Log.d("CallDetection", "Found call in log - number: '$number', type: $type")
                    return number
                } else {
                    android.util.Log.d("CallDetection", "Call log cursor is empty - no calls found")
                }
            } ?: run {
                android.util.Log.e("CallDetection", "Call log cursor is null")
            }
        } catch (e: Exception) {
            android.util.Log.e("CallDetection", "Error querying call log: ${e.message} - ${e.stackTrace}")
        }
        return null
    }

    // ── Modern (API 31+) ───────────────────────────────────────────
    @RequiresApi(Build.VERSION_CODES.S)
    inner class MyCallStateCallback :        // 👈 inner class, lives here
        TelephonyCallback(), TelephonyCallback.CallStateListener {

        private val handler = Handler(Looper.getMainLooper())

        override fun onCallStateChanged(state: Int) {
            android.util.Log.d("CallDetection", "onCallStateChanged called with state: $state")
            
            // For RINGING, delay the event to give call log time to update
            if (state == TelephonyManager.CALL_STATE_RINGING) {
                android.util.Log.d("CallDetection", "RINGING detected, scheduling delayed query")
                handler.postDelayed({
                    android.util.Log.d("CallDetection", "Executing delayed call log query")
                    val number = getLastCallNumber() ?: ""
                    android.util.Log.d("CallDetection", "Number after delay: '$number'")
                    val eventData = Arguments.createMap().apply {
                        putString("state", "RINGING")
                        putString("number", number)
                    }
                    sendEvent("CallStateChanged", eventData)
                }, 1000) // 1000ms delay to let call log update
            } else {
                // For other states, send immediately
                val eventData = Arguments.createMap().apply {
                    putString("state", when (state) {
                        TelephonyManager.CALL_STATE_OFFHOOK  -> "OFFHOOK"
                        TelephonyManager.CALL_STATE_IDLE     -> "IDLE"
                        else                                 -> "UNKNOWN"
                    })
                    putString("number", "")
                }
                sendEvent("CallStateChanged", eventData)
            }
        }
    }

    private var telephonyCallback: Any? = null   // typed as Any to avoid API-level errors

    // ── Bridge methods ─────────────────────────────────────────────
    override fun getName(): String = "CallDetection"

    @ReactMethod
    fun startListener(promise: Promise) {
        val context = reactApplicationContext

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE)
            != PackageManager.PERMISSION_GRANTED) {
            promise.reject("PERMISSION_DENIED", "READ_PHONE_STATE permission not granted")
            return
        }

        telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager

        // Register BroadcastReceiver for PHONE_STATE
        if (phoneStateReceiver == null) {
            phoneStateReceiver = PhoneStateReceiver()
            val filter = IntentFilter("android.intent.action.PHONE_STATE")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(phoneStateReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                context.registerReceiver(phoneStateReceiver, filter)
            }
            android.util.Log.d("CallDetection", "PhoneStateReceiver registered")
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // ── Android 12+ path (as fallback) ──
            val cb = MyCallStateCallback()
            telephonyCallback = cb
            telephonyManager?.registerTelephonyCallback(
                context.mainExecutor,   // 👈 runs callback on the main thread
                cb
            )
        } else {
            // ── Legacy path (Android < 12) ──
            phoneStateListener = object : android.telephony.PhoneStateListener() {
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    val eventData = Arguments.createMap().apply {
                        putString("number", phoneNumber ?: "")
                        putString("state", when (state) {
                            TelephonyManager.CALL_STATE_RINGING -> "RINGING"
                            TelephonyManager.CALL_STATE_OFFHOOK -> "OFFHOOK"
                            TelephonyManager.CALL_STATE_IDLE    -> "IDLE"
                            else -> "UNKNOWN"
                        })
                    }
                    sendEvent("CallStateChanged", eventData)
                }
            }
            telephonyManager?.listen(phoneStateListener, android.telephony.PhoneStateListener.LISTEN_CALL_STATE)
        }

        promise.resolve("Listener started")
    }

    @ReactMethod
    fun stopListener() {
        // Unregister BroadcastReceiver
        if (phoneStateReceiver != null) {
            try {
                reactApplicationContext.unregisterReceiver(phoneStateReceiver)
                android.util.Log.d("CallDetection", "PhoneStateReceiver unregistered")
            } catch (e: Exception) {
                android.util.Log.e("CallDetection", "Error unregistering receiver: ${e.message}")
            }
            phoneStateReceiver = null
        }

        // Reset state tracking
        lastState = "IDLE"
        lastNumber = ""
        cachedIncomingNumber = ""

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (telephonyCallback as? MyCallStateCallback)?.let {
                telephonyManager?.unregisterTelephonyCallback(it)
            }
            telephonyCallback = null
        } else {
            telephonyManager?.listen(phoneStateListener, android.telephony.PhoneStateListener.LISTEN_NONE)
            phoneStateListener = null
        }
        telephonyManager = null
    }

    private fun sendEvent(eventName: String, params: WritableMap) {
        reactApplicationContext
            .getJSModule(DeviceEventManagerModule.RCTDeviceEventEmitter::class.java)
            .emit(eventName, params)
    }

    @ReactMethod fun addListener(eventName: String) {}
    @ReactMethod fun removeListeners(count: Int) {}
}