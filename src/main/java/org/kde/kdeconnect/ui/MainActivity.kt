/*
 * SPDX-FileCopyrightText: 2023 Albert Vaca Cintora <albertvaka@gmail.com>
 *
 * SPDX-License-Identifier: GPL-2.0-only OR GPL-3.0-only OR LicenseRef-KDE-Accepted-GPL
 */

package org.kde.kdeconnect.ui

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.TileService
import android.util.Log
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.view.GravityCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.get
import androidx.core.view.size
import androidx.core.view.updatePadding
import androidx.drawerlayout.widget.DrawerLayout
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceManager
import com.google.android.material.navigation.NavigationView
import org.kde.kdeconnect.BackgroundService
import org.kde.kdeconnect.Device
import org.kde.kdeconnect.KdeConnect
import org.kde.kdeconnect.extensions.getParcelableExtraCompat
import org.kde.kdeconnect.extensions.setOnApplyWindowInsetsListenerCompat
import org.kde.kdeconnect.helpers.DeviceHelper
import org.kde.kdeconnect.plugins.clipboard.ClipboardDevicesOverlayService
import org.kde.kdeconnect.plugins.clipboard.ClipboardListener
import org.kde.kdeconnect.plugins.clipboard.ClipboardSyncTileService
import org.kde.kdeconnect.ui.about.AboutFragment
import org.kde.kdeconnect_tp.R
import org.kde.kdeconnect_tp.databinding.ActivityMainBinding

private const val MENU_ENTRY_ADD_DEVICE = 1 //0 means no-selection
private const val MENU_ENTRY_SETTINGS = 2
private const val MENU_ENTRY_ABOUT = 3
private const val MENU_ENTRY_CLIPBOARD_DEVICES = 4
private const val MENU_ENTRY_DEVICE_FIRST_ID = 1000 //All subsequent ids are devices in the menu
private const val MENU_ENTRY_DEVICE_UNKNOWN = 9999 //It's still a device, but we don't know which one yet
private const val STATE_SELECTED_MENU_ENTRY = "selected_entry" //Saved only in onSaveInstanceState
private const val STATE_SELECTED_DEVICE = "selected_device" //Saved persistently in preferences
private const val STATE_WELD_LIST_DETAIL = "weld_list_detail" // Weld: saved only in onSaveInstanceState

class MainActivity : AppCompatActivity(), OnSharedPreferenceChangeListener {
    private val binding by lazy { ActivityMainBinding.inflate(layoutInflater) }
    private val mNavigationView: NavigationView by lazy { binding.navigationDrawer }
    private var mDrawerLayout: DrawerLayout? = null

    private val upfrontPermissionsLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN && results[Manifest.permission.ACCESS_LOCAL_NETWORK] == true) {
            BackgroundService.ForceRefreshConnections(this)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && results[Manifest.permission.POST_NOTIFICATIONS] == true) {
            KdeConnect.getInstance().reloadAllDevicePlugins()
        }
        if (results.containsValue(true)) {
            // If PairingFragment is active, update its permissions header
            (currentFragment as? PairingFragment)?.updatePermissionsHeader()
        }
    }

    private lateinit var mNavViewDeviceName: TextView

    private var mCurrentDevice: String? = null
    private var mCurrentMenuEntry = 0
        set(value) {
            field = value
            //Enabling "go to default fragment on back" callback when user in settings or "about" fragment
            mainFragmentCallback.isEnabled = value == MENU_ENTRY_SETTINGS || value == MENU_ENTRY_ABOUT || value == MENU_ENTRY_CLIPBOARD_DEVICES
            bottomNav?.onEntrySelected(value)
        }
    private var bottomNav: WeldBottomNav? = null
    private val tileVisit = WeldTileVisit(this) // Weld
    private val preferences: SharedPreferences by lazy { getSharedPreferences("stored_menu_selection", MODE_PRIVATE) }
    private val mMapMenuToDeviceId = HashMap<MenuItem, String>()

    private val closeDrawerCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            mDrawerLayout?.closeDrawer(mNavigationView)
        }
    }

    private val mainFragmentCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            mCurrentMenuEntry = mCurrentDevice?.let { deviceIdToMenuEntryId(it) } ?: MENU_ENTRY_ADD_DEVICE
            mNavigationView.setCheckedItem(mCurrentMenuEntry)
            setContentFragment(mCurrentDevice?.let { DeviceFragment.newInstance(it, false) } ?: PairingFragment())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        if (isClipboardSyncTileLongPress() && ClipboardListener.isDevicesPopupPreferenceEnabled(this)) {
            showDevicesPopupAndFinish()
            return
        }

        DeviceHelper.initializeDeviceId(this)
        tileVisit.onCreate(savedInstanceState, isClipboardSyncTileLongPress()) // Weld

        val root = binding.root
        setContentView(root)
        WeldToolbarBand.style(root) // Weld
        mDrawerLayout = root as? DrawerLayout

        // Pad the drawer header directly: DrawerLayout's default child dispatch stops at
        // AppBarLayout (which consumes the insets via its own fitsSystemWindows), so neither
        // NavigationView nor its header ever receive a dispatch.
        root.setOnApplyWindowInsetsListenerCompat { _, insets ->
            mNavigationView.getHeaderView(0)?.updatePadding(
                top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            )
            insets
        }

        val mDrawerHeader = mNavigationView.getHeaderView(0)
        mNavViewDeviceName = mDrawerHeader.findViewById(R.id.device_name)
        val mNavViewDeviceType = mDrawerHeader.findViewById<ImageView>(R.id.device_type)

        setSupportActionBar(binding.toolbarLayout.toolbar)
        WeldToolbarTitle.attach(binding.toolbarLayout.toolbar) // Weld
        mDrawerLayout?.let {
            supportActionBar?.setDisplayHomeAsUpEnabled(true)
            val mDrawerToggle = DrawerToggle(it).apply { syncState() }
            it.addDrawerListener(mDrawerToggle)
            it.setDrawerShadow(R.drawable.drawer_shadow, GravityCompat.START)
        } ?: {
            supportActionBar?.setDisplayShowHomeEnabled(false)
            supportActionBar?.setHomeButtonEnabled(false)
        }
        bottomNav = WeldBottomNav.attachIfEnabled(
            this, mDrawerLayout, mNavigationView, root.findViewById(R.id.weld_bottom_nav), root.findViewById(R.id.weld_nav_rail),
            binding.coordinatorLayout, root.findViewById(R.id.container),
            WeldBottomNav.MenuIds(MENU_ENTRY_ADD_DEVICE, MENU_ENTRY_CLIPBOARD_DEVICES, MENU_ENTRY_SETTINGS, MENU_ENTRY_ABOUT, MENU_ENTRY_DEVICE_FIRST_ID),
            currentDevice = { mCurrentDevice },
            // Only reopen a device that still exists (it may have been unpaired meanwhile).
            openDevice = { id ->
                if (KdeConnect.getInstance().getDevice(id) != null) onDeviceSelected(id, fromDeviceList = true)
                else mNavigationView.menu.performIdentifierAction(MENU_ENTRY_ADD_DEVICE, 0)
            },
        )

        // Weld: the app's messages, over every page (they stay when the page changes).
        org.kde.kdeconnect.ui.compose.components.installWeldSnackbarLayer(this) { bottomNav?.bottomClearance?.intValue ?: 0 }

        // Note: The preference changed listener should be registered before getting the name, because getting
        // it can trigger a background fetch from the internet that will eventually update the preference
        PreferenceManager.getDefaultSharedPreferences(this).registerOnSharedPreferenceChangeListener(this)
        val deviceName = DeviceHelper.getDeviceName(this)
        mNavViewDeviceType?.setImageDrawable(DeviceHelper.deviceType.getIcon(this))
        mNavViewDeviceName.text = deviceName
        mNavigationView.setNavigationItemSelectedListener { menuItem: MenuItem ->
            mCurrentMenuEntry = menuItem.itemId
            when (mCurrentMenuEntry) {
                MENU_ENTRY_CLIPBOARD_DEVICES -> {
                    preferences.edit { putString(STATE_SELECTED_DEVICE, null) }
                    setContentFragment(ClipboardDevicesFragment())
                }

                MENU_ENTRY_ADD_DEVICE -> {
                    mCurrentDevice = null
                    preferences.edit { putString(STATE_SELECTED_DEVICE, null) }
                    setContentFragment(PairingFragment())
                }

                MENU_ENTRY_SETTINGS -> {
                    preferences.edit { putString(STATE_SELECTED_DEVICE, null) }
                    setContentFragment(SettingsFragment())
                }

                MENU_ENTRY_ABOUT -> {
                    preferences.edit { putString(STATE_SELECTED_DEVICE, null) }
                    setContentFragment(AboutFragment.newInstance())
                }

                else -> {
                    val deviceId = mMapMenuToDeviceId[menuItem]
                    onDeviceSelected(deviceId)
                }
            }
            mDrawerLayout?.closeDrawer(mNavigationView)
            true
        }

        when {
            savedInstanceState != null -> {
                Log.i(TAG, "Loading selected device from saved activity state")
                mCurrentDevice = savedInstanceState.getString(STATE_SELECTED_DEVICE)
                mCurrentMenuEntry = savedInstanceState.getInt(STATE_SELECTED_MENU_ENTRY, MENU_ENTRY_ADD_DEVICE)
                mNavigationView.setCheckedItem(mCurrentMenuEntry)
                // Weld: rotated between a device beside the list and a device as its own page -
                // reopen it the way this screen shape shows it.
                val device = mCurrentDevice
                if (bottomNav?.isActive == true && device != null && mCurrentMenuEntry >= MENU_ENTRY_DEVICE_FIRST_ID &&
                    savedInstanceState.getBoolean(STATE_WELD_LIST_DETAIL) != WeldBottomNav.isListDetail(this)
                ) {
                    onDeviceSelected(device, fromDeviceList = true)
                }
            }

            isClipboardSyncTileLongPress() -> showDevicesPage()

            !showScreenFromIntent(intent) -> {
                Log.i(TAG, "Loading selected device from persistent storage")
                onDeviceSelected(preferences.getString(STATE_SELECTED_DEVICE, null))
            }
        }

        val missingPermissions = mutableListOf<String>()

        // Upfront requests for permissions without explanation
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN
            && ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_LOCAL_NETWORK) != PERMISSION_GRANTED
            && !ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.ACCESS_LOCAL_NETWORK))
        {
            missingPermissions.add(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PERMISSION_GRANTED
            && !ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.POST_NOTIFICATIONS))
        {
            missingPermissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }

        // Check savedInstanceState to avoid requesting permissions again if the activity is recreated eg on rotation
        if (missingPermissions.isNotEmpty() && savedInstanceState == null) {
            upfrontPermissionsLauncher.launch(missingPermissions.toTypedArray())
        }
    }

    // MainActivity is singleTop, so intents sent while it's on top of the stack (eg: from notifications) arrive here
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // onNewIntent() does NOT update getIntent()/this.intent on its own - without this,
        // redirectClipboardSyncTileLongPress() (which reads this.intent, not the parameter above)
        // kept checking the stale intent MainActivity was originally launched with, so the
        // long-press redirect silently never matched whenever MainActivity was already in the
        // foreground (singleTop delivers here instead of onCreate in that case).
        setIntent(intent)
        tileVisit.onNewIntent(isClipboardSyncTileLongPress()) // Weld
        if (isClipboardSyncTileLongPress()) {
            WeldOpenWindows.closeAll(this) // Weld: nothing left open from before over the page it opens
            if (ClipboardListener.isDevicesPopupPreferenceEnabled(this)) showDevicesPopupAndFinish() else showDevicesPage()
            return
        }
        showScreenFromIntent(intent)
    }

    /**
     * MainActivity declares the QS_TILE_PREFERENCES intent-filter so upstream's ClipboardTileService
     * ("send clipboard now") can open the app on long-press - the system only allows one activity per
     * app to declare that filter, so ClipboardSyncTileService's long-press (which should open the
     * per-device clipboard/Weld-features popup instead) has to be routed here too and disambiguated
     * via the tile component the system attaches as EXTRA_COMPONENT_NAME.
     *
     * This never shows any of MainActivity's own UI for that case: it starts
     * ClipboardDevicesOverlayService (a genuine floating overlay, not another launched Activity -
     * see that class for why) and immediately finishes, so nothing of MainActivity's own task/
     * back-stack/window ever becomes visible or part of this interaction at all. Returns true if
     * it did so, meaning this Activity should do nothing else with the intent.
     */
    /** Whether this launch is ClipboardSyncTileService's long-press (vs upstream's own
     * ClipboardTileService, which shares this Activity's QS_TILE_PREFERENCES intent-filter - only
     * one activity per app may declare it - and is told apart by EXTRA_COMPONENT_NAME). */
    private fun isClipboardSyncTileLongPress(): Boolean {
        if (intent?.action != TileService.ACTION_QS_TILE_PREFERENCES) return false
        val tileComponent = intent?.getParcelableExtraCompat<ComponentName>(Intent.EXTRA_COMPONENT_NAME)
        return tileComponent?.className == ClipboardSyncTileService::class.java.name
    }

    /** The tile long-press's default: Weld's Devices page, right here in the app - the Devices tab
     * with the bottom bar, or the "Device controls" entry with the classic drawer. */
    private fun showDevicesPage() {
        if (bottomNav?.isActive == true) {
            onDeviceSelected(null) // shown as Weld's Devices page, see WeldBottomNav.substitute
            // The kept page, as it was left: the history or Add by IP may still be open on it.
            supportFragmentManager.fragments.filterIsInstance<ClipboardDevicesFragment>().forEach { it.closeOverlays() }
        } else {
            mCurrentMenuEntry = MENU_ENTRY_CLIPBOARD_DEVICES
            mNavigationView.setCheckedItem(MENU_ENTRY_CLIPBOARD_DEVICES)
            setContentFragment(ClipboardDevicesFragment())
        }
    }

    /**
     * The tile long-press with the opt-in floating popup: starts ClipboardDevicesOverlayService
     * and gets out of the way without ever showing any of this Activity's own UI.
     */
    private fun showDevicesPopupAndFinish() {
        startService(Intent(this, ClipboardDevicesOverlayService::class.java))
        if (!isFinishing) {
            // finishAndRemoveTask(), not plain finish(): a task surviving a plain finish() lingers
            // in Recents, and the system could then resurface it directly on a later long-press
            // (showing whatever was last on top) instead of redelivering the tile's intent here.
            finishAndRemoveTask()
            // Suppresses this launch-then-immediate-finish's own activity transition.
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    /**
     * Shows the screen that [intent] asks for, and applies its pairing action if it has one.
     * Returns false if the intent doesn't ask for any screen.
     * Must be called only once for each intent delivery.
     */
    private fun showScreenFromIntent(intent: Intent): Boolean {
        val intentAlreadyHandled = (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        if (intentAlreadyHandled) {
            return false
        }
        if (intent.hasExtra(FLAG_FORCE_OVERVIEW)) {
            Log.i(TAG, "Requested to start main overview")
            onDeviceSelected(null)
            return true
        }
        val deviceId = intent.getStringExtra(EXTRA_DEVICE_ID) ?: return false
        Log.i(TAG, "Loading selected device from parameter")
        val pairStatus = intent.getStringExtra(PAIR_REQUEST_STATUS)
        if (pairStatus == null) {
            onDeviceSelected(deviceId)
        } else {
            Log.i(TAG, "Pair status is $pairStatus")
            onDeviceSelected(onPairResultFromNotification(deviceId, pairStatus))
        }
        return true
    }

    override fun onDestroy() {
        super.onDestroy()
        PreferenceManager.getDefaultSharedPreferences(this).unregisterOnSharedPreferenceChangeListener(this)
    }

    private fun onPairResultFromNotification(deviceId: String, pairStatus: String): String? {
        if (pairStatus != PAIRING_PENDING) {
            val device = KdeConnect.getInstance().getDevice(deviceId)
            if (device == null) {
                Log.w(TAG, "Reject pairing - device no longer exists: $deviceId")
                return null
            }
            when (pairStatus) {
                PAIRING_ACCEPTED -> device.acceptPairing()
                PAIRING_REJECTED -> device.cancelPairing()
            }
        }
        return if (pairStatus == PAIRING_ACCEPTED || pairStatus == PAIRING_PENDING) deviceId else null
    }

    private fun deviceIdToMenuEntryId(deviceId: String?): Int {
        for ((key, value) in mMapMenuToDeviceId) {
            if (value == deviceId) {
                return key.itemId
            }
        }
        return MENU_ENTRY_DEVICE_UNKNOWN
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return if (item.itemId == android.R.id.home) {
            if (bottomNav?.onUpPressed() == true) return true
            mDrawerLayout?.openDrawer(mNavigationView)
            true
        } else {
            super.onOptionsItemSelected(item)
        }
    }

    private fun updateDeviceList() {
        val menu = mNavigationView.menu
        menu.clear()
        mMapMenuToDeviceId.clear()
        val devicesMenu = menu.addSubMenu(R.string.devices)
        var id = MENU_ENTRY_DEVICE_FIRST_ID
        val devices: Collection<Device> = KdeConnect.getInstance().devices.values
        for (device in devices) {
            if (device.isReachable && device.isPaired) {
                val item = devicesMenu.add(Menu.FIRST, id++, 1, device.name)
                item.icon = device.icon
                item.isCheckable = true
                mMapMenuToDeviceId[item] = device.deviceId
            }
        }
        val addDeviceItem = devicesMenu.add(Menu.FIRST, MENU_ENTRY_ADD_DEVICE, 1000, R.string.pair_new_device)
        addDeviceItem.setIcon(R.drawable.ic_action_content_add_circle_outline_32dp)
        addDeviceItem.isCheckable = true
        val clipboardDevicesItem = menu.add(Menu.FIRST, MENU_ENTRY_CLIPBOARD_DEVICES, 1000, R.string.clipboard_devices_menu_entry)
        clipboardDevicesItem.setIcon(R.drawable.ic_baseline_content_paste_24)
        clipboardDevicesItem.isCheckable = true
        val settingsItem = menu.add(Menu.FIRST, MENU_ENTRY_SETTINGS, 1000, R.string.settings)
        settingsItem.setIcon(R.drawable.ic_settings_white_32dp)
        settingsItem.isCheckable = true
        val aboutItem = menu.add(Menu.FIRST, MENU_ENTRY_ABOUT, 1000, R.string.about)
        aboutItem.setIcon(R.drawable.ic_baseline_info_24)
        aboutItem.isCheckable = true

        //Ids might have changed
        if (mCurrentMenuEntry >= MENU_ENTRY_DEVICE_FIRST_ID) {
            mCurrentMenuEntry = deviceIdToMenuEntryId(mCurrentDevice)
        }
        mNavigationView.setCheckedItem(mCurrentMenuEntry)
        bottomNav?.refresh()
    }

    /** For WeldSettings' About entry: About has no tab of its own with the bottom bar. */
    fun openAbout() {
        mNavigationView.menu.performIdentifierAction(MENU_ENTRY_ABOUT, 0)
    }

    override fun onStart() {
        super.onStart()
        tileVisit.onStart() // Weld
        BackgroundService.ForceRefreshConnections(applicationContext)
        KdeConnect.getInstance().addDeviceListChangedCallback("MainActivity") { runOnUiThread { updateDeviceList() } }
        updateDeviceList()
        onBackPressedDispatcher.addCallback(mainFragmentCallback)
        onBackPressedDispatcher.addCallback(closeDrawerCallback)
        if (mDrawerLayout == null) closeDrawerCallback.isEnabled = false
        bottomNav?.registerBackCallback()
    }

    override fun onStop() {
        bottomNav?.unregisterBackCallback()
        KdeConnect.getInstance().removeDeviceListChangedCallback("MainActivity")
        mainFragmentCallback.remove()
        closeDrawerCallback.remove()
        super.onStop()
        tileVisit.onStop() // Weld
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        tileVisit.onUserLeaveHint() // Weld
    }

    fun onDeviceSelected(deviceId: String?, fromDeviceList: Boolean = false) {
        mCurrentDevice = deviceId
        preferences.edit { putString(STATE_SELECTED_DEVICE, deviceId) }
        if (deviceId != null) {
            mCurrentMenuEntry = deviceIdToMenuEntryId(deviceId)
            if (mCurrentMenuEntry == MENU_ENTRY_DEVICE_UNKNOWN) {
                uncheckAllMenuItems(mNavigationView.menu)
            } else {
                mNavigationView.setCheckedItem(mCurrentMenuEntry)
            }
            setContentFragment(DeviceFragment.newInstance(deviceId, fromDeviceList || bottomNav?.isActive == true))
        } else {
            mCurrentMenuEntry = MENU_ENTRY_ADD_DEVICE
            mNavigationView.setCheckedItem(mCurrentMenuEntry)
            setContentFragment(PairingFragment())
        }
    }

    private val currentFragment: Fragment?
        get() = bottomNav?.currentPage() ?: supportFragmentManager.findFragmentById(R.id.container)

    private fun setContentFragment(fragment: Fragment) {
        if (bottomNav?.show(fragment) == true) return // Weld
        supportFragmentManager
            .beginTransaction()
            .replace(R.id.container, fragment)
            .commit()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_SELECTED_DEVICE, mCurrentDevice)
        outState.putInt(STATE_SELECTED_MENU_ENTRY, mCurrentMenuEntry)
        outState.putBoolean(STATE_WELD_LIST_DETAIL, WeldBottomNav.isListDetail(this)) // Weld
        tileVisit.onSaveInstanceState(outState) // Weld
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences, key: String?) {
        if (DeviceHelper.KEY_DEVICE_NAME_PREFERENCE == key) {
            mNavViewDeviceName.text = DeviceHelper.getDeviceName(this)
            BackgroundService.ForceRefreshConnections(this) //Re-send our identity packet
        }
    }

    private fun uncheckAllMenuItems(menu: Menu) {
        val size = menu.size
        for (i in 0 until size) {
            val item = menu[i]
            item.subMenu?.let { uncheckAllMenuItems(it) } ?: item.setChecked(false)
        }
    }

    companion object {
        private const val TAG = "MainActivity"

        const val EXTRA_DEVICE_ID = "deviceId"
        const val PAIR_REQUEST_STATUS = "pair_req_status"
        const val PAIRING_ACCEPTED = "accepted"
        const val PAIRING_REJECTED = "rejected"
        const val PAIRING_PENDING = "pending"
        const val FLAG_FORCE_OVERVIEW = "forceOverview"
    }

    private inner class DrawerToggle(drawerLayout: DrawerLayout) : ActionBarDrawerToggle(
        this,  /* host Activity */
        drawerLayout,  /* DrawerLayout object */
        R.string.open,  /* "open drawer" description */
        R.string.close /* "close drawer" description */
    ) {
        override fun onDrawerClosed(drawerView: View) {
            super.onDrawerClosed(drawerView)
            closeDrawerCallback.isEnabled = false
        }

        override fun onDrawerOpened(drawerView: View) {
            super.onDrawerOpened(drawerView)
            closeDrawerCallback.isEnabled = true
        }
    }

}
