package com.ralvyathaya.airlock

import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

internal fun appCheckProvider() = PlayIntegrityAppCheckProviderFactory.getInstance()
