package com.smsbridge.ui.settings

import android.Manifest
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.provider.Telephony
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.smsbridge.R
import com.smsbridge.databinding.FragmentSettingsBinding
import com.smsbridge.databinding.ItemPermissionBinding
import com.smsbridge.service.CleanupWorker
import com.smsbridge.util.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SettingsFragment : Fragment() {

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!
    private lateinit var settings: AppSettings

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { renderPermissions() }

    private val genericLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { renderPermissions() }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        settings = AppSettings(requireContext())
        loadSettings()
        binding.btnSaveSettings.setOnClickListener { saveSettings() }
    }

    override fun onResume() {
        super.onResume()
        renderPermissions()
    }

    private fun loadSettings() {
        binding.etHttpTimeout.setText(settings.httpTimeoutSec.toString())
        binding.etLogRetention.setText(settings.logRetentionDays.toString())
        binding.etMaxLogEntries.setText(settings.maxLogEntries.toString())
        binding.switchOnlyFailedLogs.isChecked = settings.keepOnlyFailedLogs
        binding.etAutoDeleteForwarded.setText(settings.autoDeleteForwardedDays.toString())
        binding.etDefaultRetryCount.setText(settings.defaultRetryCount.toString())
        binding.etDefaultRetryDelay.setText(settings.defaultRetryDelaySec.toString())
    }

    private fun saveSettings() {
        binding.etHttpTimeout.text?.toString()?.toIntOrNull()?.let { settings.httpTimeoutSec = it }
        binding.etLogRetention.text?.toString()?.toIntOrNull()?.let { settings.logRetentionDays = it }
        binding.etMaxLogEntries.text?.toString()?.toIntOrNull()?.let { settings.maxLogEntries = it }
        settings.keepOnlyFailedLogs = binding.switchOnlyFailedLogs.isChecked
        binding.etAutoDeleteForwarded.text?.toString()?.toIntOrNull()?.let { settings.autoDeleteForwardedDays = it }
        binding.etDefaultRetryCount.text?.toString()?.toIntOrNull()?.let { settings.defaultRetryCount = it }
        binding.etDefaultRetryDelay.text?.toString()?.toIntOrNull()?.let { settings.defaultRetryDelaySec = it }
        // Reflect any clamping back into the fields
        loadSettings()
        Toast.makeText(requireContext(), R.string.settings_saved, Toast.LENGTH_SHORT).show()
        // Apply the new retention windows right away instead of waiting for the daily job.
        val appContext = requireContext().applicationContext
        CoroutineScope(Dispatchers.IO).launch { runCatching { CleanupWorker.cleanNow(appContext) } }
    }

    // ── Permissions & status ────────────────────────────────────────────────

    private data class PermRow(
        val label: String,
        val granted: Boolean,
        val actionLabel: String,
        /** False when the granted state can't be queried (e.g. OEM autostart) — always shows the button. */
        val statusKnown: Boolean = true,
        val onAction: () -> Unit
    )

    private fun renderPermissions() {
        val ctx = requireContext()
        binding.permissionsContainer.removeAllViews()
        buildRows(ctx).forEach { row ->
            val rb = ItemPermissionBinding.inflate(layoutInflater, binding.permissionsContainer, false)
            rb.tvPermName.text = row.label
            if (row.statusKnown && row.granted) {
                rb.tvPermGranted.visibility = View.VISIBLE
                rb.btnPermAction.visibility = View.GONE
            } else {
                rb.tvPermGranted.visibility = View.GONE
                rb.btnPermAction.visibility = View.VISIBLE
                rb.btnPermAction.text = row.actionLabel
                rb.btnPermAction.setOnClickListener { row.onAction() }
            }
            binding.permissionsContainer.addView(rb.root)
        }
    }

    private fun isPermGranted(perm: String): Boolean =
        ContextCompat.checkSelfPermission(requireContext(), perm) == PackageManager.PERMISSION_GRANTED

    private fun buildRows(ctx: Context): List<PermRow> {
        val rows = mutableListOf<PermRow>()

        // Default SMS app role — the most important one
        val isDefault = Telephony.Sms.getDefaultSmsPackage(ctx) == ctx.packageName
        rows.add(PermRow(getString(R.string.perm_default_sms), isDefault, getString(R.string.enable)) {
            requestDefaultSmsRole()
        })

        // Runtime permissions
        rows.add(runtimeRow(R.string.perm_read_sms, Manifest.permission.READ_SMS))
        rows.add(runtimeRow(R.string.perm_receive_sms, Manifest.permission.RECEIVE_SMS))
        rows.add(runtimeRow(R.string.perm_send_sms, Manifest.permission.SEND_SMS))
        rows.add(runtimeRow(R.string.perm_contacts, Manifest.permission.READ_CONTACTS))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            rows.add(runtimeRow(R.string.perm_notifications, Manifest.permission.POST_NOTIFICATIONS))
        }
        rows.add(runtimeRow(R.string.perm_camera, Manifest.permission.CAMERA))

        // Battery optimization exemption
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
        val ignoringBattery = pm.isIgnoringBatteryOptimizations(ctx.packageName)
        rows.add(PermRow(getString(R.string.perm_battery), ignoringBattery, getString(R.string.enable)) {
            requestIgnoreBattery()
        })

        // OEM autostart — can't be queried via any API, so always offer an "Open" shortcut.
        // Critical on MIUI/ColorOS/Vivo/etc: without it the app won't restart after reboot or swipe-away.
        rows.add(PermRow(getString(R.string.perm_autostart), false, getString(R.string.open), statusKnown = false) {
            openAutostartSettings()
        })

        return rows
    }

    private fun runtimeRow(labelRes: Int, perm: String) = PermRow(
        getString(labelRes), isPermGranted(perm), getString(R.string.grant)
    ) { permLauncher.launch(arrayOf(perm)) }

    private fun requestDefaultSmsRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = requireContext().getSystemService(RoleManager::class.java)
            if (roleManager.isRoleAvailable(RoleManager.ROLE_SMS)) {
                genericLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_SMS))
                return
            }
        }
        @Suppress("DEPRECATION")
        val intent = Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT).apply {
            putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, requireContext().packageName)
        }
        genericLauncher.launch(intent)
    }

    /**
     * Opens the manufacturer's autostart / background-launch manager. There is no public API
     * to read or set this, so we try the known OEM screens and fall back to the app's details page.
     */
    private fun openAutostartSettings() {
        val pm = requireContext().packageManager
        val candidates = listOf(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            ComponentName("com.letv.android.letvsafe", "com.letv.android.letvsafe.AutobootManageActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
            ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            ComponentName("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"),
            ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity")
        )
        for (component in candidates) {
            val intent = Intent().setComponent(component)
            if (pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null) {
                try {
                    Toast.makeText(requireContext(), R.string.autostart_hint, Toast.LENGTH_LONG).show()
                    genericLauncher.launch(intent)
                    return
                } catch (e: Exception) { /* try next */ }
            }
        }
        // Fallback: app details page, where most OEMs surface an Autostart toggle.
        Toast.makeText(requireContext(), R.string.autostart_hint, Toast.LENGTH_LONG).show()
        try {
            genericLauncher.launch(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.parse("package:${requireContext().packageName}"))
            )
        } catch (e: Exception) {
            Toast.makeText(requireContext(), R.string.autostart_not_found, Toast.LENGTH_LONG).show()
        }
    }

    private fun requestIgnoreBattery() {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(Uri.parse("package:${requireContext().packageName}"))
        try {
            genericLauncher.launch(intent)
        } catch (e: Exception) {
            // Fall back to the general battery-optimization settings list
            genericLauncher.launch(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
