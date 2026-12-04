package com.monolith.freeze

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    companion object {
        private const val PREFS = "monolith_freeze_prefs"
        private const val KEY_LIST = "freeze_list"
        private const val KEY_PAIRED = "adb_paired_once"

        private val PROTECTED_PACKAGES = setOf(
            "com.monolith.freeze",
            "android",
            "com.android.systemui",
            "com.android.settings",
            "com.android.phone",
            "com.android.providers.settings",
            "com.sec.android.app.launcher"
        )
    }

    private enum class FilterTab { FREEZE_LIST, FROZEN, USER, SYSTEM }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var loadJob: Job? = null

    private lateinit var tvStatusDot: View
    private lateinit var tvStatusTitle: TextView
    private lateinit var tvStatusSub: TextView
    private lateinit var btnStatusAction: MaterialButton
    private lateinit var btnPairAction: MaterialButton
    private lateinit var btnFreezeMarked: MaterialButton
    private lateinit var btnUnfreezeAll: MaterialButton
    private lateinit var etSearch: EditText
    private lateinit var chipGroup: ChipGroup
    private lateinit var chipList: Chip
    private lateinit var chipFrozen: Chip
    private lateinit var chipUser: Chip
    private lateinit var chipSystem: Chip
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var rvApps: RecyclerView
    private lateinit var tvEmpty: TextView
    private lateinit var tvCount: TextView

    private lateinit var adapter: AppAdapter
    private var allApps: List<AppItem> = emptyList()
    private var currentTab: FilterTab = FilterTab.USER
    private var searchQuery: String = ""
    private var defaultLauncherPkg: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatusDot = findViewById(R.id.tvStatusDot)
        tvStatusTitle = findViewById(R.id.tvStatusTitle)
        tvStatusSub = findViewById(R.id.tvStatusSub)
        btnStatusAction = findViewById(R.id.btnStatusAction)
        btnPairAction = findViewById(R.id.btnPairAction)
        btnFreezeMarked = findViewById(R.id.btnFreezeMarked)
        btnUnfreezeAll = findViewById(R.id.btnUnfreezeAll)
        etSearch = findViewById(R.id.etSearch)
        chipGroup = findViewById(R.id.chipGroup)
        chipList = findViewById(R.id.chipList)
        chipFrozen = findViewById(R.id.chipFrozen)
        chipUser = findViewById(R.id.chipUser)
        chipSystem = findViewById(R.id.chipSystem)
        swipeRefresh = findViewById(R.id.swipeRefresh)
        rvApps = findViewById(R.id.rvApps)
        tvEmpty = findViewById(R.id.tvEmpty)
        tvCount = findViewById(R.id.tvCount)

        defaultLauncherPkg = resolveDefaultLauncher()

        adapter = AppAdapter(
            onToggleFreeze = { item -> handleToggleFreeze(item) },
            onToggleBookmark = { item -> handleToggleBookmark(item) },
            onRowClick = { item -> handleRowClick(item) }
        )

        rvApps.layoutManager = LinearLayoutManager(this)
        rvApps.adapter = adapter

        swipeRefresh.setColorSchemeColors(ContextCompat.getColor(this, R.color.ice_cyan))
        swipeRefresh.setProgressBackgroundColorSchemeColor(ContextCompat.getColor(this, R.color.surface_card))
        swipeRefresh.setOnRefreshListener {
            tryAutoConnectAndLoad()
        }

        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim().orEmpty()
                applyFilter()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        chipGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            currentTab = when (checkedIds.firstOrNull()) {
                R.id.chipList -> FilterTab.FREEZE_LIST
                R.id.chipFrozen -> FilterTab.FROZEN
                R.id.chipSystem -> FilterTab.SYSTEM
                else -> FilterTab.USER
            }
            applyFilter()
        }

        btnPairAction.setOnClickListener { showPairDialog() }
        btnStatusAction.setOnClickListener { handleConnectButton() }
        btnFreezeMarked.setOnClickListener { freezeAllMarked() }
        btnUnfreezeAll.setOnClickListener { confirmUnfreezeAll() }

        if (getFreezeList().isNotEmpty()) {
            currentTab = FilterTab.FREEZE_LIST
            chipList.isChecked = true
        } else {
            currentTab = FilterTab.USER
            chipUser.isChecked = true
        }

        updateStatusBanner()
        tryAutoConnectAndLoad()
    }

    override fun onResume() {
        super.onResume()
        updateStatusBanner()
    }

    private fun resolveDefaultLauncher(): String? {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    }

    private fun isPairedOnce(): Boolean =
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_PAIRED, false)

    private fun markPairedOnce() {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_PAIRED, true).apply()
    }

    private fun getFreezeList(): MutableSet<String> {
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_LIST, emptySet())?.toMutableSet() ?: mutableSetOf()
    }

    private fun saveFreezeList(set: Set<String>) {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_LIST, set)
            .apply()
    }

    private fun updateStatusBanner(connecting: Boolean = false) {
        val connected = AdbEngine.isConnected(this)
        when {
            connected -> {
                tvStatusDot.setBackgroundResource(R.drawable.dot_green)
                tvStatusTitle.text = "Standalone Freeze Ready"
                tvStatusSub.text = "Built-in Wireless ADB connected (No Shizuku)"
                btnStatusAction.visibility = View.GONE
                btnPairAction.visibility = View.GONE
            }
            connecting -> {
                tvStatusDot.setBackgroundResource(R.drawable.dot_amber)
                tvStatusTitle.text = "Connecting..."
                tvStatusSub.text = "Discovering Wireless Debugging port..."
                btnStatusAction.visibility = View.GONE
                btnPairAction.visibility = View.VISIBLE
            }
            isPairedOnce() -> {
                tvStatusDot.setBackgroundResource(R.drawable.dot_amber)
                tvStatusTitle.text = "Not Connected"
                tvStatusSub.text = "Turn on Wireless Debugging & tap Connect"
                btnStatusAction.visibility = View.VISIBLE
                btnStatusAction.text = "Connect"
                btnPairAction.visibility = View.VISIBLE
            }
            else -> {
                tvStatusDot.setBackgroundResource(R.drawable.dot_amber)
                tvStatusTitle.text = "One-Time Setup Needed"
                tvStatusSub.text = "Pair once with Wireless Debugging (No Shizuku)"
                btnStatusAction.visibility = View.VISIBLE
                btnStatusAction.text = "Connect"
                btnPairAction.visibility = View.VISIBLE
            }
        }
    }

    private fun tryAutoConnectAndLoad() {
        if (!AdbEngine.isConnected(this) && isPairedOnce()) {
            updateStatusBanner(connecting = true)
            scope.launch {
                AdbEngine.autoConnect(this@MainActivity, 4500L)
                updateStatusBanner(connecting = false)
                loadApps()
            }
        } else {
            loadApps()
        }
    }

    private fun handleConnectButton() {
        updateStatusBanner(connecting = true)
        scope.launch {
            val res = AdbEngine.autoConnect(this@MainActivity, 5000L)
            updateStatusBanner(connecting = false)
            if (res.getOrNull() == true) {
                markPairedOnce()
                Toast.makeText(this@MainActivity, "Connected! Ready to freeze.", Toast.LENGTH_SHORT).show()
                loadApps()
            } else {
                showManualConnectDialog(res.exceptionOrNull()?.message)
            }
        }
    }

    private fun showPairDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 28, 56, 8)
        }
        val tvHelp = TextView(this).apply {
            text = "Open Settings > Developer options > Wireless debugging > Pair device with pairing code (use split-screen so the code stays visible)."
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
            textSize = 12f
            setPadding(0, 0, 0, 20)
        }
        val etPort = EditText(this).apply {
            hint = "Pairing Port (e.g. 37421)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
        }
        val etCode = EditText(this).apply {
            hint = "6-digit Pairing Code"
            inputType = InputType.TYPE_CLASS_NUMBER
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
        }
        layout.addView(tvHelp)
        layout.addView(etPort)
        layout.addView(etCode)

        AlertDialog.Builder(this, R.style.MonolithDialog)
            .setTitle("One-Time Wireless Pairing")
            .setView(layout)
            .setPositiveButton("Pair & Connect") { _, _ ->
                val port = etPort.text.toString().trim().toIntOrNull()
                val code = etCode.text.toString().trim()
                if (port == null || code.length != 6) {
                    Toast.makeText(this, "Enter valid port and 6-digit code", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                updateStatusBanner(connecting = true)
                scope.launch {
                    val pairRes = AdbEngine.pair(this@MainActivity, port, code)
                    if (pairRes.getOrNull() == true) {
                        markPairedOnce()
                        Toast.makeText(this@MainActivity, "Paired! Connecting...", Toast.LENGTH_SHORT).show()
                        val connRes = AdbEngine.autoConnect(this@MainActivity, 5000L)
                        updateStatusBanner(connecting = false)
                        if (connRes.getOrNull() == true) {
                            Toast.makeText(this@MainActivity, "Connected! Ready for 1-tap Complete Freeze.", Toast.LENGTH_LONG).show()
                            loadApps()
                        } else {
                            showManualConnectDialog("Paired successfully! Enter the main Wireless Debugging port to connect.")
                        }
                    } else {
                        updateStatusBanner(connecting = false)
                        Toast.makeText(
                            this@MainActivity,
                            "Pairing failed: ${pairRes.exceptionOrNull()?.message ?: "Check port/code"}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            .setNeutralButton("Dev Settings") { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                } catch (_: Throwable) {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showManualConnectDialog(reason: String?) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 28, 56, 8)
        }
        val tvHelp = TextView(this).apply {
            text = (if (!reason.isNullOrBlank()) "$reason\n\n" else "") +
                "Make sure Wireless Debugging is ON, then enter the Port shown under 'IP address & Port' (or tap Pair if not paired yet)."
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
            textSize = 12f
            setPadding(0, 0, 0, 16)
        }
        val etPort = EditText(this).apply {
            hint = "Wireless Debugging Port (e.g. 41235)"
            inputType = InputType.TYPE_CLASS_NUMBER
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
        }
        layout.addView(tvHelp)
        layout.addView(etPort)

        AlertDialog.Builder(this, R.style.MonolithDialog)
            .setTitle("Connect Wireless Debugging")
            .setView(layout)
            .setPositiveButton("Connect") { _, _ ->
                val port = etPort.text.toString().trim().toIntOrNull()
                if (port == null) {
                    Toast.makeText(this, "Enter a valid port number", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                updateStatusBanner(connecting = true)
                scope.launch {
                    val res = AdbEngine.connectPort(this@MainActivity, port)
                    updateStatusBanner(connecting = false)
                    if (res.getOrNull() == true) {
                        markPairedOnce()
                        Toast.makeText(this@MainActivity, "Connected!", Toast.LENGTH_SHORT).show()
                        loadApps()
                    } else {
                        Toast.makeText(
                            this@MainActivity,
                            "Connection failed: ${res.exceptionOrNull()?.message ?: "Pair first"}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            .setNeutralButton("Pair First") { _, _ -> showPairDialog() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun loadApps() {
        loadJob?.cancel()
        swipeRefresh.isRefreshing = true
        loadJob = scope.launch {
            val freezeList = getFreezeList()
            val list = withContext(Dispatchers.IO) {
                val disabledViaShell = if (AdbEngine.isConnected(this@MainActivity)) {
                    AdbEngine.getDisabledPackages(this@MainActivity)
                } else emptySet()

                val pm = packageManager
                val installed = pm.getInstalledApplications(PackageManager.MATCH_DISABLED_COMPONENTS)
                installed.mapNotNull { info ->
                    val pkg = info.packageName
                    if (pkg == packageName) return@mapNotNull null
                    val isSys = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                        (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                    val isFrozen = !info.enabled || disabledViaShell.contains(pkg)
                    val label = try {
                        pm.getApplicationLabel(info).toString()
                    } catch (_: Throwable) {
                        pkg
                    }
                    val icon = try {
                        pm.getApplicationIcon(info)
                    } catch (_: Throwable) {
                        pm.defaultActivityIcon
                    }
                    val isProtected = PROTECTED_PACKAGES.contains(pkg) || pkg == defaultLauncherPkg
                    AppItem(
                        packageName = pkg,
                        label = label,
                        icon = icon,
                        isSystem = isSys,
                        isFrozen = isFrozen,
                        isInFreezeList = freezeList.contains(pkg),
                        isProtected = isProtected
                    )
                }.sortedWith(
                    compareByDescending<AppItem> { it.isFrozen }
                        .thenBy { it.label.lowercase() }
                )
            }
            allApps = list
            updateChipCounts()
            applyFilter()
            swipeRefresh.isRefreshing = false
        }
    }

    private fun updateChipCounts() {
        chipList.text = "Freeze List (${allApps.count { it.isInFreezeList }})"
        chipFrozen.text = "Frozen (${allApps.count { it.isFrozen }})"
        chipUser.text = "User (${allApps.count { !it.isSystem }})"
        chipSystem.text = "System (${allApps.count { it.isSystem }})"
    }

    private fun applyFilter() {
        val q = searchQuery.lowercase()
        val filtered = allApps.filter { app ->
            val tabMatch = when (currentTab) {
                FilterTab.FREEZE_LIST -> app.isInFreezeList
                FilterTab.FROZEN -> app.isFrozen
                FilterTab.USER -> !app.isSystem
                FilterTab.SYSTEM -> app.isSystem
            }
            val queryMatch = q.isEmpty() ||
                app.label.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q)
            tabMatch && queryMatch
        }
        adapter.submitList(filtered)
        tvCount.text = "${filtered.size} apps"
        tvEmpty.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        tvEmpty.text = when {
            q.isNotEmpty() -> "No apps matching \"$searchQuery\""
            currentTab == FilterTab.FREEZE_LIST -> "Tap the pin icon on any app to add it to your Freeze List."
            currentTab == FilterTab.FROZEN -> "No frozen apps yet."
            else -> "No apps found."
        }
    }

    private suspend fun ensureConnected(): Boolean {
        if (AdbEngine.isConnected(this)) return true
        updateStatusBanner(connecting = true)
        val res = AdbEngine.autoConnect(this, 4500L)
        updateStatusBanner(connecting = false)
        if (res.getOrNull() == true) {
            markPairedOnce()
            return true
        }
        if (!isPairedOnce()) {
            showPairDialog()
        } else {
            showManualConnectDialog("Turn on Wireless Debugging in Developer Options to connect.")
        }
        return false
    }

    private fun handleToggleFreeze(item: AppItem) {
        if (item.isProtected) {
            Toast.makeText(this, "Core system app is protected", Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            if (!ensureConnected()) return@launch
            val res = if (item.isFrozen) {
                AdbEngine.unfreezePackage(this@MainActivity, item.packageName)
            } else {
                val set = getFreezeList()
                if (set.add(item.packageName)) saveFreezeList(set)
                AdbEngine.freezePackage(this@MainActivity, item.packageName)
            }

            if (res.isSuccess) {
                val action = if (item.isFrozen) "Unfrozen" else "Frozen"
                Toast.makeText(this@MainActivity, "${item.label}: $action", Toast.LENGTH_SHORT).show()
                loadApps()
            } else {
                Toast.makeText(
                    this@MainActivity,
                    "Failed: ${res.output.ifBlank { "Exit ${res.exitCode}" }}",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun handleToggleBookmark(item: AppItem) {
        val set = getFreezeList()
        val added = if (set.contains(item.packageName)) {
            set.remove(item.packageName)
            false
        } else {
            set.add(item.packageName)
            true
        }
        saveFreezeList(set)
        allApps = allApps.map {
            if (it.packageName == item.packageName) it.copy(isInFreezeList = added) else it
        }
        updateChipCounts()
        applyFilter()
    }

    private fun handleRowClick(item: AppItem) {
        if (item.isFrozen) {
            AlertDialog.Builder(this, R.style.MonolithDialog)
                .setTitle(item.label)
                .setMessage("Unfreeze and open ${item.label}?")
                .setPositiveButton("Unfreeze & Open") { _, _ ->
                    scope.launch {
                        if (!ensureConnected()) return@launch
                        val res = AdbEngine.unfreezePackage(this@MainActivity, item.packageName)
                        if (res.isSuccess) {
                            loadApps()
                            val intent = packageManager.getLaunchIntentForPackage(item.packageName)
                            if (intent != null) {
                                startActivity(intent)
                            } else {
                                Toast.makeText(this@MainActivity, "Unfrozen", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            Toast.makeText(this@MainActivity, "Failed: ${res.output}", Toast.LENGTH_LONG).show()
                        }
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        } else {
            val intent = packageManager.getLaunchIntentForPackage(item.packageName)
            if (intent != null) startActivity(intent)
        }
    }

    private fun freezeAllMarked() {
        val targets = allApps.filter { it.isInFreezeList && !it.isFrozen && !it.isProtected }
        if (targets.isEmpty()) {
            Toast.makeText(this, "All pinned apps are already frozen (or Freeze List is empty)", Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            if (!ensureConnected()) return@launch
            swipeRefresh.isRefreshing = true
            var ok = 0
            for (app in targets) {
                if (AdbEngine.freezePackage(this@MainActivity, app.packageName).isSuccess) ok++
            }
            Toast.makeText(this@MainActivity, "Frozen $ok/${targets.size} apps", Toast.LENGTH_SHORT).show()
            loadApps()
        }
    }

    private fun confirmUnfreezeAll() {
        val targets = allApps.filter { it.isFrozen && it.isInFreezeList }
        if (targets.isEmpty()) {
            Toast.makeText(this, "No frozen apps in your Freeze List", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this, R.style.MonolithDialog)
            .setTitle("Unfreeze All Pinned?")
            .setMessage("Re-enable ${targets.size} frozen apps in your Freeze List?")
            .setPositiveButton("Unfreeze All") { _, _ ->
                scope.launch {
                    if (!ensureConnected()) return@launch
                    swipeRefresh.isRefreshing = true
                    var ok = 0
                    for (app in targets) {
                        if (AdbEngine.unfreezePackage(this@MainActivity, app.packageName).isSuccess) ok++
                    }
                    Toast.makeText(this@MainActivity, "Unfrozen $ok/${targets.size} apps", Toast.LENGTH_SHORT).show()
                    loadApps()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
