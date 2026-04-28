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

class CallDetectionModule(reactContext: ReactApplicationContext) :
    ReactContextBaseJavaModule(reactContext) {

    private var telephonyManager: TelephonyManager? = null

    // ── Legacy (API < 31) ──────────────────────────────────────────
    private var phoneStateListener: android.telephony.PhoneStateListener? = null

    // ── Modern (API 31+) ───────────────────────────────────────────
    @RequiresApi(Build.VERSION_CODES.S)
    inner class MyCallStateCallback :        // 👈 inner class, lives here
        TelephonyCallback(), TelephonyCallback.CallStateListener {

        override fun onCallStateChanged(state: Int) {
            val eventData = Arguments.createMap().apply {
                putString("state", when (state) {
                    TelephonyManager.CALL_STATE_RINGING  -> "RINGING"
                    TelephonyManager.CALL_STATE_OFFHOOK  -> "OFFHOOK"
                    TelephonyManager.CALL_STATE_IDLE     -> "IDLE"
                    else                                 -> "UNKNOWN"
                })
                // Note: number is NOT available via TelephonyCallback for privacy reasons
            }
            sendEvent("CallStateChanged", eventData)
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

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // ── Android 12+ path ──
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