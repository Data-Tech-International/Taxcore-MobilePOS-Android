package online.taxcore.pos.ui.splash

import android.annotation.SuppressLint
import android.os.Bundle
import android.os.Handler
import android.view.View
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade
import com.bumptech.glide.request.transition.DrawableCrossFadeFactory
import com.google.firebase.crashlytics.FirebaseCrashlytics
import online.taxcore.pos.AppSession
import online.taxcore.pos.R
import online.taxcore.pos.data.PrefService
import online.taxcore.pos.data.api.APIClient
import online.taxcore.pos.data.api.ApiService
import online.taxcore.pos.data.api.handleCertificates.CertAuthority
import online.taxcore.pos.data.local.CertManager
import online.taxcore.pos.data.local.TaxesManager
import online.taxcore.pos.data.models.StatusResponse
import online.taxcore.pos.data.services.AppService
import online.taxcore.pos.databinding.SplashActivityBinding
import online.taxcore.pos.helpers.AlertDialogHelper
import online.taxcore.pos.ui.base.BaseActivity
import online.taxcore.pos.ui.dashboard.DashboardActivity
import online.taxcore.pos.utils.TCUtil
import online.taxcore.pos.utils.isOffline
import online.taxcore.pos.utils.longToast
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.io.IOException

@SuppressLint("CustomSplashScreen")
class SplashActivity : BaseActivity() {

    private lateinit var binding: SplashActivityBinding
    lateinit var prefService: PrefService
    private var hasCert: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = SplashActivityBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // PrefService has internal recovery for corrupted EncryptedSharedPreferences.
        // This outer try-catch is a last-resort fallback for edge cases like
        // MasterKeys.getOrCreate() failing before internal recovery can handle it.
        prefService = try {
            PrefService(this)
        } catch (ex: Exception) {
            FirebaseCrashlytics.getInstance().recordException(ex)
            // Reset only the preferences and their master key; the Realm journal
            // of signed invoices and the stored certificates are kept
            PrefService.resetStorage(this)
            PrefService(this)
        }

        setAppSession()
        setLogoImage()

        if (isOffline()) {
            val errorMessage: Int = if (AppSession.isAppConfigured) {
                R.string.error_no_internet_message
            } else R.string.error_require_internet_message

            AlertDialogHelper.showNotInternetDialog(this, messageText = errorMessage) {
                DashboardActivity.start(this, null)
            }
            return
        }

        startAppConfig()
    }

    private fun setAppSession() {
        hasCert = prefService.hasCertInstalled()
        val useESDCServer = prefService.useESDCServer()
        val isAppConfigured = prefService.isAppConfigured()

        AppSession.let {
            it.isAppConfigured = isAppConfigured
            it.shouldAskForConfiguration = !hasCert && !useESDCServer
        }

        if (AppSession.isAppConfigured.not()) {
            prefService.setUseVsdcServer()
        }
    }

    private fun startAppConfig() {

        binding.splashLoadingBar.visibility = View.VISIBLE

        val isConfigured = prefService.isAppConfigured()
        val hasCert = prefService.hasCertInstalled()

        if (isConfigured && hasCert) {
            fetchTaxes()
            return
        }

        @Suppress("DEPRECATION")
        Handler().postDelayed({
            DashboardActivity.start(this, null)
        }, 2000)
    }

    private fun createVsdcService(): ApiService? {
        return try {
            val activeCert = prefService.loadActiveCertName()
            val certPass = prefService.loadPfxPass(activeCert)

            val cert = CertManager.loadCert(activeCert)

            val certAuthority = CertAuthority.certificateParams(cert!!.pfxData, certPass)

            APIClient.vsdc(certAuthority)

        } catch (err: Exception) {
            longToast(getString(R.string.error_wrong_pass_or_file))
            return null
        }
    }

    private fun fetchTaxes() {
        val apiServer = createVsdcService()

        if (apiServer == null) {
            binding.splashLoadingBar.visibility = View.GONE
            DashboardActivity.start(this@SplashActivity, true)
            return
        }

        val pac = prefService.loadGlobalPac()
        if (pac.isEmpty()) {
            DashboardActivity.start(this@SplashActivity, null)
            return
        }

        val protocolVersion = prefService.loadProtocolVersion()
        apiServer.getTaxes(protocolVersion.value, pac).enqueue(onFetchTaxLabelsCallback)
    }

    private val onFetchTaxLabelsCallback = object : Callback<StatusResponse> {
        override fun onFailure(call: Call<StatusResponse>, t: Throwable) {
            // Offline or SDC unreachable: keep the configuration and the saved tax rates
            longToast(getString(R.string.warning_sdc_unreachable_cached_taxes))
            DashboardActivity.start(this@SplashActivity, null)
        }

        override fun onResponse(call: Call<StatusResponse>, response: Response<StatusResponse>) {

            if (response.isSuccessful.not()) {
                val errorMessage = try {
                    response.errorBody()?.string()
                } catch (e: IOException) {
                    null
                }

                val isAuthError = response.code() == 401 || response.code() == 403 ||
                        errorMessage?.contains("PAC") == true

                if (isAuthError) {
                    // The SDC rejected the certificate or PAC, configure again
                    AppService.resetConfiguration {
                        prefService.removeConfiguration()
                        prefService.setAppConfigured(false)
                    }

                    longToast(getString(R.string.error_sdc_credentials_rejected))
                } else {
                    // Server or other errors: keep the configuration and the saved tax rates
                    longToast(getString(R.string.warning_sdc_unreachable_cached_taxes))
                }

                DashboardActivity.start(this@SplashActivity, null)
                return
            }

            val taxRateResponse = response.body()
            val isTaxesSaved = taxRateResponse?.let {
                val certOid = prefService.loadCertData().tinOid
                val taxItems = it.getTaxLabels(certOid)

                TaxesManager.replaceActiveTaxItems(taxItems)
            } ?: false

            if (isTaxesSaved.not()) {
                longToast(getString(R.string.warning_sdc_unreachable_cached_taxes))
            }

            DashboardActivity.start(this@SplashActivity, null)
        }
    }

    private fun setLogoImage() {
        val factory = DrawableCrossFadeFactory.Builder().setCrossFadeEnabled(true).build()
        val envLogo = prefService.loadEnvLogo()

        val logoImage = envLogo.ifBlank {
            val tinOID = prefService.loadTinOid()
            TCUtil.getEnvLogo(tinOID)
        }

        Glide.with(this)
            .load(logoImage)
            .transition(withCrossFade(factory))
            .error(R.drawable.tax_core_logo_splash)
            .into(binding.splashLogoImageView)
    }
}
