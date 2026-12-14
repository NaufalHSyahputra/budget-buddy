package app.financialgps

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeUIViewController
import app.financialgps.data.FinanceStore
import app.financialgps.ui.theme.AppColors
import app.financialgps.ui.theme.LatteColors
import app.financialgps.ui.theme.MochaColors
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask
import platform.UIKit.UIColor
import platform.UIKit.UIStatusBarStyle
import platform.UIKit.UIStatusBarStyleDarkContent
import platform.UIKit.UIStatusBarStyleLightContent
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIViewAutoresizingFlexibleHeight
import platform.UIKit.UIViewAutoresizingFlexibleWidth
import platform.UIKit.UIViewController
import platform.UIKit.addChildViewController
import platform.UIKit.didMoveToParentViewController

fun MainViewController(): UIViewController = FinancialGpsViewController()

@OptIn(ExperimentalForeignApi::class)
private class FinancialGpsViewController : UIViewController(nibName = null, bundle = null) {
    private val settings = FinanceStore(settingsDatabasePath(), automationKeys = app.financialgps.data.InMemoryAutomationKeys(),
        featurePlatform = app.financialgps.domain.FeaturePlatform.IOS)
    private var colors = LatteColors

    override fun preferredStatusBarStyle(): UIStatusBarStyle =
        if (colors.isDark) UIStatusBarStyleLightContent else UIStatusBarStyleDarkContent

    @OptIn(ExperimentalComposeUiApi::class)
    override fun viewDidLoad() {
        super.viewDidLoad()
        val systemIsDark = traitCollection.userInterfaceStyle == UIUserInterfaceStyle.UIUserInterfaceStyleDark
        applyColors(if (settings.settings.value.themeMode.isDark(systemIsDark)) MochaColors else LatteColors)

        val compose = ComposeUIViewController(configure = { opaque = false }) {
            FinancialGpsApp(settings, onResolvedThemeChanged = ::applyColors)
        }
        addChildViewController(compose)
        compose.view.setFrame(view.bounds)
        compose.view.autoresizingMask = UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleHeight
        view.addSubview(compose.view)
        compose.didMoveToParentViewController(this)
    }

    private fun applyColors(resolved: AppColors) {
        colors = resolved
        val surface = resolved.surface
        view.backgroundColor = UIColor(
            red = surface.red.toDouble(),
            green = surface.green.toDouble(),
            blue = surface.blue.toDouble(),
            alpha = 1.0,
        )
        setNeedsStatusBarAppearanceUpdate()
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun settingsDatabasePath(): String {
    val directory = checkNotNull(NSFileManager.defaultManager.URLForDirectory(
        directory = NSApplicationSupportDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null,
    ))
    val database = checkNotNull(directory.URLByAppendingPathComponent("financial-gps.db"))
    // Preserve the app's offline storage policy for the database directory.
    directory.setResourceValue(true, forKey = NSURLIsExcludedFromBackupKey, error = null)
    return checkNotNull(database.path)
}
