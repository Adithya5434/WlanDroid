package dev.adi.wlandroid

import android.app.Application
import dev.adi.wlandroid.core.network.DiagnosticsEngine
import dev.adi.wlandroid.core.network.LanScannerEngine
import dev.adi.wlandroid.core.network.NetworkInfoProvider
import dev.adi.wlandroid.core.network.PortScannerEngine
import dev.adi.wlandroid.core.network.WebDnsEngine
import dev.adi.wlandroid.core.network.WifiCellularEngine
import dev.adi.wlandroid.core.oui.OuiLookupEngine
import dev.adi.wlandroid.data.local.WlanDroidDatabase
import dev.adi.wlandroid.data.local.SettingsRepository

class AppContainer(application: Application) {
    val database: WlanDroidDatabase = WlanDroidDatabase.getInstance(application)
    val settings: SettingsRepository = SettingsRepository(application)
    val ouiLookup: OuiLookupEngine = OuiLookupEngine(application)
    val networkInfo: NetworkInfoProvider = NetworkInfoProvider(application)
    val lanScanner: LanScannerEngine = LanScannerEngine(application, ouiLookup)
    val portScanner: PortScannerEngine = PortScannerEngine()
    val diagnostics: DiagnosticsEngine = DiagnosticsEngine()
    val wifiCellular: WifiCellularEngine = WifiCellularEngine(application)
    val webDns: WebDnsEngine = WebDnsEngine(application)
    val stateHolder: WlanDroidStateHolder = WlanDroidStateHolder(
        context = application,
        database = database,
        settingsRepo = settings,
        networkInfo = networkInfo,
        lanScanner = lanScanner,
        portScanner = portScanner,
        diagnostics = diagnostics,
        wifiCellular = wifiCellular,
        webDns = webDns,
        ouiLookup = ouiLookup
    )
}

class WlanDroidApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
