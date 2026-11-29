package com.ralvyathaya.airlock

import android.app.Application
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck

class AirlockApplication : Application() {
    val firebase: FirebaseApp? by lazy { FirebaseApp.getApps(this).firstOrNull() }

    override fun onCreate() {
        super.onCreate()
        firebase?.let { FirebaseAppCheck.getInstance(it).installAppCheckProviderFactory(appCheckProvider()) }
    }
}
