package com.pbxapplab

import android.app.Application
import com.facebook.react.PackageList
import com.facebook.react.ReactApplication
import com.facebook.react.ReactHost
import com.facebook.react.ReactNativeApplicationEntryPoint.loadReactNative
import com.facebook.react.defaults.DefaultReactHost.getDefaultReactHost

class MainApplication : Application(), ReactApplication {

  override val reactHost: ReactHost by lazy {
    getDefaultReactHost(
      context = applicationContext,
      packageList =
        PackageList(this).packages.apply {
          add(CallDetectionPackage()) // 👈 moved here
        },
    )
  }

  // 👇 remove the getPackages() override entirely — it doesn't exist in bridgeless

  override fun onCreate() {
    super.onCreate()
    loadReactNative(this)
  }
}