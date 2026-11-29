package com.ralvyathaya.airlock

import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

internal fun appCheckProvider() = DebugAppCheckProviderFactory.getInstance()
