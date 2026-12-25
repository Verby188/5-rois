package com.verby188.admobwidget

import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.common.api.Scope

object Auth {
    /** Lecture seule des rapports AdMob, rien d'autre. */
    val request: AuthorizationRequest = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/admob.readonly")))
        .build()
}
