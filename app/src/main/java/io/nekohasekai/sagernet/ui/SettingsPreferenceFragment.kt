package io.nekohasekai.sagernet.ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.preference.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.preference.EditTextPreferenceModifiers
import io.nekohasekai.sagernet.ktx.*
import io.nekohasekai.sagernet.utils.Theme
import moe.matsuri.nb4a.ui.*

class SettingsPreferenceFragment : PreferenceFragmentCompat() {

    private lateinit var isProxyApps: SwitchPreference

    private lateinit var globalCustomConfig: EditConfigPreference


    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        listView.layoutManager = FixedLinearLayoutManager(listView)
    }

    private val reloadListener = Preference.OnPreferenceChangeListener { _, _ ->
        needReload()
        true
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        preferenceManager.preferenceDataStore = DataStore.configurationStore
        DataStore.initGlobal()
        addPreferencesFromResource(R.xml.global_preferences)

        val appTheme = findPreference<ColorPickerPreference>(Key.APP_THEME)!!
        appTheme.setOnPreferenceChangeListener { _, newTheme ->
            if (DataStore.serviceState.started) {
                SagerNet.reloadService()
            }
            val theme = Theme.getTheme(newTheme as Int)
            app.setTheme(theme)
            requireActivity().apply {
                setTheme(theme)
                ActivityCompat.recreate(this)
            }
            true
        }

        val nightTheme = findPreference<SimpleMenuPreference>(Key.NIGHT_THEME)!!
        nightTheme.setOnPreferenceChangeListener { _, newTheme ->
            Theme.currentNightMode = (newTheme as String).toInt()
            Theme.applyNightTheme()
            true
        }
        val mixedPort = findPreference<EditTextPreference>(Key.MIXED_PORT)!!
        val serviceMode = findPreference<Preference>(Key.SERVICE_MODE)!!
        val allowAccess = findPreference<SwitchPreference>(Key.ALLOW_ACCESS)!!
        val localProxyAuthEnabled = findPreference<SwitchPreference>(Key.LOCAL_PROXY_AUTH_ENABLED)!!
        val localProxyAuthToken = findPreference<EditTextPreference>(Key.LOCAL_PROXY_AUTH_TOKEN)!!
        val clashApiSecret = findPreference<EditTextPreference>(Key.CLASH_API_SECRET)!!
        val copyClashApiSecret = findPreference<Preference>("copyClashApiSecret")!!
        val globalAllowInsecure = findPreference<SwitchPreference>(Key.GLOBAL_ALLOW_INSECURE)!!
        val appendHttpProxy = findPreference<SwitchPreference>(Key.APPEND_HTTP_PROXY)!!

        val showDirectSpeed = findPreference<SwitchPreference>(Key.SHOW_DIRECT_SPEED)!!
        val ipv6Mode = findPreference<Preference>(Key.IPV6_MODE)!!
        val trafficSniffing = findPreference<Preference>(Key.TRAFFIC_SNIFFING)!!

        val bypassLan = findPreference<SwitchPreference>(Key.BYPASS_LAN)!!
        val bypassLanInCore = findPreference<SwitchPreference>(Key.BYPASS_LAN_IN_CORE)!!

        val remoteDns = findPreference<EditTextPreference>(Key.REMOTE_DNS)!!
        val directDns = findPreference<EditTextPreference>(Key.DIRECT_DNS)!!
        val enableDnsRouting = findPreference<SwitchPreference>(Key.ENABLE_DNS_ROUTING)!!
        val enableFakeDns = findPreference<SwitchPreference>(Key.ENABLE_FAKEDNS)!!

        val logLevel = findPreference<LongClickListPreference>(Key.LOG_LEVEL)!!
        val mtu = findPreference<MTUPreference>(Key.MTU)!!
        globalCustomConfig = findPreference(Key.GLOBAL_CUSTOM_CONFIG)!!
        globalCustomConfig.useConfigStore(Key.GLOBAL_CUSTOM_CONFIG)

        logLevel.dialogLayoutResource = R.layout.layout_loglevel_help
        logLevel.setOnPreferenceChangeListener { _, _ ->
            needRestart()
            true
        }
        logLevel.setOnLongClickListener {
            if (context == null) return@setOnLongClickListener true

            val view = EditText(context).apply {
                inputType = EditorInfo.TYPE_CLASS_NUMBER
                var size = DataStore.logBufSize
                if (size == 0) size = 200
                setText(size.toString())
            }

            MaterialAlertDialogBuilder(requireContext()).setTitle("Log buffer size (kb)")
                .setView(view)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    DataStore.logBufSize = view.text.toString().toIntOrNull() ?: 200
                    if (DataStore.logBufSize <= 0) DataStore.logBufSize = 200
                    needRestart()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            true
        }

        mixedPort.setOnBindEditTextListener(EditTextPreferenceModifiers.Port)

        val metedNetwork = findPreference<Preference>(Key.METERED_NETWORK)!!
        if (Build.VERSION.SDK_INT < 28) {
            metedNetwork.remove()
        }
        isProxyApps = findPreference(Key.PROXY_APPS)!!
        isProxyApps.setOnPreferenceChangeListener { _, newValue ->
            startActivity(Intent(activity, AppManagerActivity::class.java))
            if (newValue as Boolean) DataStore.dirty = true
            newValue
        }

        val profileTrafficStatistics =
            findPreference<SwitchPreference>(Key.PROFILE_TRAFFIC_STATISTICS)!!
        val speedInterval = findPreference<SimpleMenuPreference>(Key.SPEED_INTERVAL)!!
        profileTrafficStatistics.isEnabled = speedInterval.value.toString() != "0"
        speedInterval.setOnPreferenceChangeListener { _, newValue ->
            profileTrafficStatistics.isEnabled = newValue.toString() != "0"
            needReload()
            true
        }

        serviceMode.setOnPreferenceChangeListener { _, _ ->
            if (DataStore.serviceState.started) SagerNet.stopService()
            true
        }

        val tunImplementation = findPreference<SimpleMenuPreference>(Key.TUN_IMPLEMENTATION)!!
        val resolveDestination = findPreference<SwitchPreference>(Key.RESOLVE_DESTINATION)!!
        val acquireWakeLock = findPreference<SwitchPreference>(Key.ACQUIRE_WAKE_LOCK)!!
        val enableClashAPI = findPreference<SwitchPreference>(Key.ENABLE_CLASH_API)!!
        enableClashAPI.setOnPreferenceChangeListener { _, newValue ->
            (activity as MainActivity?)?.refreshNavMenu(newValue as Boolean)
            needReload()
            true
        }

        mixedPort.onPreferenceChangeListener = reloadListener
        appendHttpProxy.onPreferenceChangeListener = reloadListener
        showDirectSpeed.onPreferenceChangeListener = reloadListener
        trafficSniffing.onPreferenceChangeListener = reloadListener
        bypassLan.onPreferenceChangeListener = reloadListener
        bypassLanInCore.onPreferenceChangeListener = reloadListener
        mtu.onPreferenceChangeListener = reloadListener

        enableFakeDns.onPreferenceChangeListener = reloadListener
        remoteDns.onPreferenceChangeListener = reloadListener
        directDns.onPreferenceChangeListener = reloadListener
        enableDnsRouting.onPreferenceChangeListener = reloadListener

        // Review 3.3 & 1.1: mask sensitive tokens in EditText and summary
        val passwordBindListener = EditTextPreference.OnBindEditTextListener { editText ->
            editText.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val maskedSummaryProvider = Preference.SummaryProvider<EditTextPreference> { pref ->
            if (pref.text.isNullOrBlank()) {
                getString(androidx.preference.R.string.not_set)
            } else {
                "••••••••"
            }
        }
        localProxyAuthToken.setOnBindEditTextListener(passwordBindListener)
        localProxyAuthToken.summaryProvider = maskedSummaryProvider
        clashApiSecret.setOnBindEditTextListener(passwordBindListener)
        clashApiSecret.summaryProvider = maskedSummaryProvider
        copyClashApiSecret.setOnPreferenceClickListener {
            val copied = SagerNet.trySetPrimaryClip(DataStore.ensureClashApiSecret())
            Toast.makeText(
                requireContext(),
                if (copied) R.string.clash_api_secret_copied else R.string.clash_api_secret_copy_failed,
                Toast.LENGTH_SHORT
            ).show()
            true
        }

        ipv6Mode.onPreferenceChangeListener = reloadListener

        // Review 1.2 & 3.1: guide user on LAN access + local proxy auth interaction
        allowAccess.setOnPreferenceChangeListener { _, newValue ->
            val enabled = newValue as Boolean
            if (enabled && context != null) {
                val builder = MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.allow_access_warning_title)
                    .setPositiveButton(android.R.string.ok, null)
                if (DataStore.localProxyAuthEnabled) {
                    val token = DataStore.ensureLocalProxyAuthToken()
                    builder.setMessage(R.string.allow_access_warning_with_auth)
                        .setNeutralButton(R.string.copy_token) { _, _ ->
                            SagerNet.trySetPrimaryClip(token)
                        }
                } else {
                    builder.setMessage(R.string.allow_access_warning_no_auth)
                }
                builder.show()
            }
            needReload()
            true
        }

        localProxyAuthEnabled.setOnPreferenceChangeListener { _, newValue ->
            val enabled = newValue as Boolean
            if (!enabled && DataStore.allowAccess && context != null) {
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.disable_auth_lan_warning_title)
                    .setMessage(R.string.disable_auth_lan_warning_message)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        localProxyAuthEnabled.isChecked = false
                        needReload()
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
                return@setOnPreferenceChangeListener false
            }
            needReload()
            true
        }
        localProxyAuthToken.onPreferenceChangeListener = reloadListener
        clashApiSecret.onPreferenceChangeListener = reloadListener

        // Review 1.5: confirm before globally disabling TLS verification
        globalAllowInsecure.setOnPreferenceChangeListener { _, newValue ->
            val enabled = newValue as Boolean
            if (enabled && context != null) {
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.global_allow_insecure_confirm_title)
                    .setMessage(R.string.global_allow_insecure_confirm_message)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        globalAllowInsecure.isChecked = true
                        needReload()
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
                return@setOnPreferenceChangeListener false
            }
            needReload()
            true
        }

        resolveDestination.onPreferenceChangeListener = reloadListener
        tunImplementation.onPreferenceChangeListener = reloadListener
        acquireWakeLock.onPreferenceChangeListener = reloadListener
        globalCustomConfig.onPreferenceChangeListener = reloadListener
    }

    override fun onResume() {
        super.onResume()

        if (::isProxyApps.isInitialized) {
            isProxyApps.isChecked = DataStore.proxyApps
        }
        if (::globalCustomConfig.isInitialized) {
            globalCustomConfig.notifyChanged()
        }
    }

}