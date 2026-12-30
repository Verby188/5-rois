package com.verby188.cinqrois

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.webkit.*
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.gms.ads.OnUserEarnedRewardListener
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import java.util.concurrent.atomic.AtomicBoolean
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability
import com.google.firebase.messaging.FirebaseMessaging
import com.google.android.play.core.review.ReviewManagerFactory

/** Interface exposée au JS pour déclencher le redémarrage après mise à jour. */
class AndroidBridge(private val activity: MainActivity) {
    @android.webkit.JavascriptInterface
    fun completeUpdate() {
        activity.runOnUiThread {
            activity.appUpdateManager.completeUpdate()
        }
    }

    @android.webkit.JavascriptInterface
    fun requestReview() {
        activity.runOnUiThread {
            activity.showInAppReview()
        }
    }

    @android.webkit.JavascriptInterface
    fun showInterstitial() {
        activity.runOnUiThread {
            activity.showInterstitialAd()
        }
    }

    @android.webkit.JavascriptInterface
    fun showRewarded() {
        activity.runOnUiThread {
            activity.showRewardedAd()
        }
    }
}

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var adView: AdView
    private lateinit var consentInformation: ConsentInformation
    private val isMobileAdsInitializeCalled = AtomicBoolean(false)
    private var interstitialAd: InterstitialAd? = null
    // ID de l'unite "Interstitiel fin de partie" (console AdMob).
    // ID de TEST Google si besoin de revalider le cablage : ca-app-pub-3940256099942544/1033173712
    private val interstitialAdUnitId = "ca-app-pub-6145497382360748/1750052165"
    private var rewardedAd: RewardedAd? = null
    // Unite "Annuler un coup" (console AdMob) : ca-app-pub-6145497382360748/4561447136
    // On valide d'abord le cablage avec l'ID de TEST Google ci-dessous, puis on bascule
    // sur la ligne LIVE (commenter TEST / decommenter LIVE) une fois le flux confirme.
    // private val rewardedAdUnitId = "ca-app-pub-3940256099942544/5224354917"          // TEST
    private val rewardedAdUnitId = "ca-app-pub-6145497382360748/4561447136"       // LIVE
    private var pendingCode: String? = null
    private var pendingNotifData: String? = null

    // ── In-App Updates ──
    val appUpdateManager by lazy { AppUpdateManagerFactory.create(this) }
    private val UPDATE_REQUEST_CODE = 1234

    private val installStateListener = InstallStateUpdatedListener { state ->
        if (state.installStatus() == InstallStatus.DOWNLOADED) {
            // Mise à jour téléchargée : notifier le JS pour afficher une bannière
            webView.post {
                webView.evaluateJavascript(
                    "if(typeof onUpdateReady==='function')onUpdateReady();", null
                )
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.setFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN,
            WindowManager.LayoutParams.FLAG_FULLSCREEN
        )
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            or View.SYSTEM_UI_FLAG_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        )

        // L'init du SDK Mobile Ads + le préchargement des pubs sont désormais
        // déclenchés APRÈS le recueil du consentement RGPD (voir setupConsentAndAds()).

        // ── Extraire le code d'invitation AVANT de charger la WebView (pattern U9) ──
        val notifType = intent?.getStringExtra("type")
        if (notifType == "gameInvite") {
            val code = intent?.getStringExtra("code") ?: ""
            if (code.isNotEmpty()) pendingCode = code
        }

        // Demander la permission notifications (Android 13+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(
                    arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1001
                )
            }
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        webView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }

        adView = AdView(this).apply {
            adUnitId = "ca-app-pub-6145497382360748/7978022975"
            // Bannière adaptive — s'ajuste à la largeur de l'écran
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getMetrics(metrics)
            val adWidth = (metrics.widthPixels / metrics.density).toInt()
            setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(this@MainActivity, adWidth))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        layout.addView(webView)
        layout.addView(adView)
        setContentView(layout)
        setupBackButton()

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccessFromFileURLs = true
            allowUniversalAccessFromFileURLs = true
            mediaPlaybackRequiresUserGesture = false
            cacheMode = WebSettings.LOAD_DEFAULT
            setSupportZoom(false)
            displayZoomControls = false
            builtInZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
        }

        webView.addJavascriptInterface(AndroidBridge(this), "Android")

        webView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                request.grant(request.resources)
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                return when {
                    url.startsWith("sms:") || url.startsWith("smsto:") -> {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        true
                    }
                    url.startsWith("tel:") -> {
                        startActivity(Intent(Intent.ACTION_DIAL, Uri.parse(url)))
                        true
                    }
                    url.startsWith("mailto:") -> {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        true
                    }
                    // Inscription au test de Total 10 : dans le vrai navigateur, car Google
                    // refuse la connexion à un compte depuis une WebView.
                    url.startsWith("https://verby188.github.io/Total-10/") -> {
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        } catch (e: Exception) {
                            // Aucun navigateur installé
                        }
                        true
                    }
                    // Liens externes non-web (Discord, Play Store, etc.) :
                    // http/https restent dans la WebView ; tout le reste
                    // (market://, discord://, intent://, etc.) est confié au
                    // système Android, qui ouvre l'app appropriée.
                    !url.startsWith("http://") && !url.startsWith("https://") -> {
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        } catch (e: Exception) {
                            // Aucune app pour ce lien : on ignore proprement
                            // plutôt que de laisser la WebView planter.
                        }
                        true
                    }
                    else -> false
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                super.onPageFinished(view, url)
                // Injecter le FCM token
                getFcmTokenAndInject()
                // Injecter le code deep link si en attente
                pendingCode?.let { code ->
                    injectCode(code)
                    pendingCode = null
                }
                // Injecter les données de notification si en attente
                pendingNotifData?.let { data ->
                    injectNotification(data)
                    pendingNotifData = null
                }
            }
        }

        // Charger la page — code passé via hash si cold start depuis notification
        val startUrl = if (pendingCode != null) {
            val code = pendingCode!!
            pendingCode = null
            "file:///android_asset/index.html#invite=$code"
        } else {
            "file:///android_asset/index.html"
        }
        webView.loadUrl(startUrl)

        handleIntent(intent)
        checkForUpdate()

        // ── Consentement RGPD (UMP) → puis init pubs/médiation ──
        setupConsentAndAds()
    }

    // ── Consentement RGPD (UMP) + initialisation des pubs ──
    // Recueille le consentement AVANT d'initialiser le SDK Mobile Ads.
    // Sans ça, les réseaux de médiation (Meta, AppLovin, Pangle…) ne diffusent pas en UE.
    private fun setupConsentAndAds() {
        val params = ConsentRequestParameters.Builder().build()
        // ── Pour TESTER le formulaire en debug, dé-commenter le bloc ci-dessous
        //    (remplace TEST_DEVICE_HASH par le hash affiché dans le logcat au 1er lancement) :
        // val debugSettings = com.google.android.ump.ConsentDebugSettings.Builder(this)
        //     .setDebugGeography(com.google.android.ump.ConsentDebugSettings.DebugGeography.DEBUG_GEOGRAPHY_EEA)
        //     .addTestDeviceHashedId("TEST_DEVICE_HASH")
        //     .build()
        // val params = ConsentRequestParameters.Builder().setConsentDebugSettings(debugSettings).build()

        consentInformation = UserMessagingPlatform.getConsentInformation(this)
        consentInformation.requestConsentInfoUpdate(
            this,
            params,
            {
                // Infos de consentement à jour → afficher le formulaire si nécessaire
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(this) { formError ->
                    if (formError != null) {
                        Log.w("UMP", "Formulaire consentement: ${formError.errorCode} - ${formError.message}")
                    }
                    if (consentInformation.canRequestAds()) {
                        initializeMobileAdsSdk()
                    }
                }
            },
            { requestError ->
                Log.w("UMP", "MAJ consentement échouée: ${requestError.errorCode} - ${requestError.message}")
                // Échec réseau : on tente quand même si un consentement antérieur autorise les pubs
                if (consentInformation.canRequestAds()) {
                    initializeMobileAdsSdk()
                }
            }
        )

        // Cas où le consentement a déjà été recueilli lors d'une session précédente
        if (consentInformation.canRequestAds()) {
            initializeMobileAdsSdk()
        }
    }

    private fun initializeMobileAdsSdk() {
        // Garde anti double-init (le chemin synchrone et le callback peuvent tous deux appeler)
        if (isMobileAdsInitializeCalled.getAndSet(true)) return
        MobileAds.initialize(this) {
            // SDK + adaptateurs de médiation initialisés → on charge les pubs
            runOnUiThread {
                adView.loadAd(AdRequest.Builder().build())   // bannière
                loadInterstitial()                            // interstitiel fin de partie
                loadRewarded()                                // pub récompensée (annulation)
            }
        }
    }

    /** À câbler plus tard sur un bouton "Confidentialité" pour permettre à l'utilisateur de revoir son choix. */
    fun showPrivacyOptions() {
        UserMessagingPlatform.showPrivacyOptionsForm(this) { formError ->
            if (formError != null) {
                Log.w("UMP", "Options confidentialité: ${formError.errorCode} - ${formError.message}")
            }
        }
    }

    // ── In-App Updates ──
    private fun checkForUpdate() {
        appUpdateManager.registerListener(installStateListener)
        appUpdateManager.appUpdateInfo.addOnSuccessListener { info ->
            if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE
                && info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE)
            ) {
                appUpdateManager.startUpdateFlowForResult(
                    info,
                    this,
                    AppUpdateOptions.newBuilder(AppUpdateType.FLEXIBLE).build(),
                    UPDATE_REQUEST_CODE
                )
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == UPDATE_REQUEST_CODE && resultCode != Activity.RESULT_OK) {
            // L'utilisateur a refusé ou annulé — on réessaiera au prochain lancement
        }
    }

    private fun getFcmTokenAndInject() {
        FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
            if (task.isSuccessful) {
                val token = task.result
                webView.post {
                    webView.evaluateJavascript("if(typeof onFcmToken==='function')onFcmToken('$token');", null)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return

        val notifType = intent.getStringExtra("type")
        if (notifType != null) {
            val code = intent.getStringExtra("code") ?: ""
            val from = intent.getStringExtra("senderName") ?: intent.getStringExtra("from") ?: ""

            if (notifType == "gameInvite" && code.isNotEmpty()) {
                // App en avant-plan (warm start) → injecter directement
                // App fermée (cold start) → pendingCode déjà consommé dans loadUrl
                if (::webView.isInitialized && webView.url != null) {
                    injectCode(code)
                }
                return
            }

            // Autres types de notifications (friendRequest, etc.)
            val data = """{"type":"$notifType","code":"$code","from":"$from"}"""
            if (::webView.isInitialized && webView.url != null) {
                injectNotification(data)
            } else {
                pendingNotifData = data
            }
            return
        }

        // Deep link cinqcouronnes://join/CODE
        val uri = intent.data ?: return
        val code = extractCode(uri) ?: return
        if (::webView.isInitialized && webView.url != null) {
            injectCode(code)
        } else {
            pendingCode = code
        }
    }

    private fun extractCode(uri: Uri): String? {
        if (uri.scheme == "cinqcouronnes" && uri.host == "join") {
            val path = uri.pathSegments.firstOrNull()
            if (path?.length == 6) return path.uppercase()
        }
        if (uri.scheme == "https") {
            val code = uri.getQueryParameter("code")
            if (code?.length == 6) return code.uppercase()
        }
        return null
    }

    private fun injectCode(code: String) {
        webView.post {
            webView.evaluateJavascript(
                "if(typeof onDeepLinkCode==='function')onDeepLinkCode('$code');",
                null
            )
        }
    }

    private fun injectNotification(data: String) {
        webView.post {
            webView.evaluateJavascript(
                "if(typeof onFcmMessage==='function')onFcmMessage('${data.replace("'", "\\'")}');",
                null
            )
        }
    }

    // Appelé par le service FCM quand notification reçue en foreground
    fun showInAppReview() {
        val reviewManager = ReviewManagerFactory.create(this)
        reviewManager.requestReviewFlow().addOnCompleteListener { request ->
            if (request.isSuccessful) {
                reviewManager.launchReviewFlow(this, request.result)
            }
        }
    }

    // ── Interstitiel de fin de partie ──
    fun loadInterstitial() {
        Log.d("INTER", "loadInterstitial() appelé")
        InterstitialAd.load(
            this,
            interstitialAdUnitId,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    interstitialAd = ad
                    Log.d("INTER", "chargé OK")
                    ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                        override fun onAdDismissedFullScreenContent() {
                            // Pub fermée : on précharge la suivante pour la prochaine partie.
                            interstitialAd = null
                            loadInterstitial()
                        }
                        override fun onAdFailedToShowFullScreenContent(e: AdError) {
                            Log.e("INTER", "échec affichage : ${e.code} ${e.message}")
                            interstitialAd = null
                            loadInterstitial()
                        }
                    }
                }
                override fun onAdFailedToLoad(error: LoadAdError) {
                    // Pas de remplissage / erreur : on retentera au prochain appel.
                    interstitialAd = null
                    Log.e("INTER", "échec chargement : ${error.code} ${error.message}")
                }
            }
        )
    }

    /** Appelé depuis le JS (saveGameHistory) à la fin d'une partie. */
    fun showInterstitialAd() {
        Log.d("INTER", "showInterstitialAd() appelé — pub prête ? ${interstitialAd != null}")
        val ad = interstitialAd
        if (ad != null) {
            ad.show(this)
        } else {
            // Pas encore prêt : on relance un chargement pour la prochaine fin de partie.
            loadInterstitial()
        }
    }

    // ── Pub récompensée : annulation de coup ──
    fun loadRewarded() {
        Log.d("REWARD", "loadRewarded() appelé")
        RewardedAd.load(
            this,
            rewardedAdUnitId,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedAd = ad
                    Log.d("REWARD", "chargé OK")
                    ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                        override fun onAdDismissedFullScreenContent() {
                            // Pub fermée : on précharge la suivante.
                            rewardedAd = null
                            loadRewarded()
                        }
                        override fun onAdFailedToShowFullScreenContent(e: AdError) {
                            Log.e("REWARD", "échec affichage : ${e.code} ${e.message}")
                            rewardedAd = null
                            loadRewarded()
                            notifyRewardFailed()
                        }
                    }
                }
                override fun onAdFailedToLoad(error: LoadAdError) {
                    // Pas de remplissage / erreur : on retentera au prochain appel.
                    rewardedAd = null
                    Log.e("REWARD", "échec chargement : ${error.code} ${error.message}")
                }
            }
        )
    }

    /** Appelé depuis le JS (onUndoClick) quand les annulations gratuites sont épuisées. */
    fun showRewardedAd() {
        Log.d("REWARD", "showRewardedAd() — pub prête ? ${rewardedAd != null}")
        val ad = rewardedAd
        if (ad != null) {
            ad.show(this) { _ ->
                // L'utilisateur a regardé la pub → on autorise l'annulation côté JS.
                webView.post {
                    webView.evaluateJavascript(
                        "if(typeof onRewardEarned==='function')onRewardEarned();", null
                    )
                }
            }
        } else {
            // Pas encore prête (remplissage) : on relance un chargement et on prévient le JS.
            loadRewarded()
            notifyRewardFailed()
        }
    }

    private fun notifyRewardFailed() {
        webView.post {
            webView.evaluateJavascript(
                "if(typeof onRewardFailed==='function')onRewardFailed();", null
            )
        }
    }

    fun onMessageReceived(data: Map<String, String>) {
        val json = data.entries.joinToString(",") { "\"${it.key}\":\"${it.value}\"" }
        injectNotification("{$json}")
    }

    // Bouton / geste « Retour » : l'écran de jeu le gère d'abord (fermer une fenêtre,
    // revenir au menu, confirmer avant de quitter une partie). onBackPressed() n'est
    // plus appelé sur Android 16 avec targetSdk 36, d'où le dispatcher.
    private fun setupBackButton() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                webView.evaluateJavascript("typeof crBack==='function'&&crBack()===true") { handled ->
                    when {
                        handled == "true" -> Unit
                        webView.canGoBack() -> webView.goBack()
                        else -> finish()
                    }
                }
            }
        })
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
        adView.resume()
        // Si une mise à jour flexible a été téléchargée pendant que l'app était en arrière-plan
        appUpdateManager.appUpdateInfo.addOnSuccessListener { info ->
            if (info.installStatus() == InstallStatus.DOWNLOADED) {
                webView.post {
                    webView.evaluateJavascript(
                        "if(typeof onUpdateReady==='function')onUpdateReady();", null
                    )
                }
            }
        }
    }
    override fun onPause() { super.onPause(); webView.onPause(); adView.pause() }
    override fun onDestroy() {
        super.onDestroy()
        appUpdateManager.unregisterListener(installStateListener)
        adView.destroy()
    }
}
