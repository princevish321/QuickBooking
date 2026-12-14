package com.quickbooking.app.data.local

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import com.quickbooking.app.data.model.InstalledUpiApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object UpiAppResolver {

    /** Package names that are known to handle UPI deep links (wallets, banks, UPI apps). */
    internal val KNOWN_UPI_PACKAGES: List<String> = listOf(
        "com.google.android.apps.nbu.paisa.user",
        "com.phonepe.app",
        "net.one97.paytm",
        "com.naviapp",
        "com.nextbillion.groww",
        "com.dreamplug.androidapp",
        "com.snapwork.hdfc",
        "com.enstage.wibmo.hdfc",
        "in.org.npci.upiapp",
        "in.amazon.mShop.android.shopping",
        "com.whatsapp",
        "com.csam.icici.bank.imobile",
        "com.sbi.lotusintouch"
    )

    @Volatile
    private var cache: List<InstalledUpiApp>? = null

    private val LOCK = Any()

    /**
     * Returns installed UPI-handling apps (packageName + label), deduped and sorted by label.
     * Result is cached in-memory until [invalidate] is called. Safe to call from any thread;
     * package-manager queries run on Dispatchers.IO.
     */
    suspend fun getInstalledUpiApps(context: Context): List<InstalledUpiApp> {
        cachedOrNull()?.let { return it }
        return withContext(Dispatchers.IO) {
            cachedOrNull()?.let { return@withContext it }
            val resolved = queryInstalledUpiApps(context.applicationContext)
            synchronized(LOCK) {
                val existing = cache
                if (existing != null) {
                    existing
                } else {
                    cache = resolved
                    resolved
                }
            }
        }
    }

    fun invalidate() {
        synchronized(LOCK) {
            cache = null
        }
    }

    /**
     * Fast installed check for a specific package. Safe to call from main thread.
     */
    fun isInstalled(context: Context, packageName: String): Boolean {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return false
        return try {
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkg, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun cachedOrNull(): List<InstalledUpiApp>? = cache

    /**
     * Package-manager work must be called from Dispatchers.IO only (see [getInstalledUpiApps]).
     *
     * Visibility fix: query with MATCH_ALL (not MATCH_DEFAULT_ONLY) and with both DEFAULT
     * and BROWSABLE categories, so wallets/banks that are not plain browsers show up.
     * Explicit per-package probes catch apps that are installed but not returned by the
     * generic queries; they are only accepted after verifying that they handle upi://pay.
     */
    internal fun queryInstalledUpiApps(context: Context): List<InstalledUpiApp> {
        val pm = context.packageManager
        val ownPackage = context.packageName
        val payIntent = upiViewIntent("upi://pay")
        val genericIntent = upiViewIntent("upi://")

        val primary = queryExportedHandlers(pm, payIntent, ownPackage)

        // The generic upi:// query can surface apps that only handle non-payment UPI
        // links (e.g. mandates). Keep them only after they verify against upi://pay.
        val genericMatches = queryExportedHandlers(pm, genericIntent, ownPackage)
        val secondary = linkedMapOf<String, String>()
        for ((pkg, label) in genericMatches) {
            if (primary.containsKey(pkg)) continue
            if (resolveExportedHandlerForPackage(pm, pkg, payIntent, ownPackage) == null) continue
            secondary[pkg] = label
        }

        val explicit = linkedMapOf<String, String>()
        for (pkg in KNOWN_UPI_PACKAGES) {
            if (pkg == ownPackage) continue
            if (!isPackageVisible(pm, pkg)) continue
            // Installed is not enough: verify this package really resolves upi://pay.
            val handler = resolveExportedHandlerForPackage(pm, pkg, payIntent, ownPackage) ?: continue
            explicit[pkg] = labelOf(pm, handler, pkg)
        }

        val packages = mergeUpiPackages(primary.keys, secondary.keys, explicit.keys, ownPackage)
        return packages.map { pkg ->
            InstalledUpiApp(
                packageName = pkg,
                label = primary[pkg] ?: secondary[pkg] ?: explicit[pkg] ?: pkg
            )
        }.sortedBy { it.label.lowercase() }
    }

    private fun upiViewIntent(uri: String): Intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
        addCategory(Intent.CATEGORY_DEFAULT)
        addCategory(Intent.CATEGORY_BROWSABLE)
    }

    private fun queryExportedHandlers(
        pm: PackageManager,
        intent: Intent,
        ownPackage: String
    ): LinkedHashMap<String, String> {
        val found = linkedMapOf<String, String>()
        val matches = try {
            pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
        } catch (_: Exception) {
            emptyList()
        }
        for (info in matches) {
            val pkg = info.activityInfo?.packageName?.trim().orEmpty()
            if (!isExportedUpiHandler(
                    packageName = pkg,
                    exported = info.activityInfo?.exported == true,
                    handlesUpiPay = true,
                    ownPackage = ownPackage
                )
            ) continue
            if (found.containsKey(pkg)) continue
            found[pkg] = labelOf(pm, info, pkg)
        }
        return found
    }

    private fun resolveExportedHandlerForPackage(
        pm: PackageManager,
        pkg: String,
        upiPayIntent: Intent,
        ownPackage: String
    ): ResolveInfo? {
        val scoped = Intent(upiPayIntent).setPackage(pkg)
        // A resolve query scoped to this package keeps one app's chooser entry from
        // masking another's, while still requiring genuine upi://pay support.
        val matches = try {
            pm.queryIntentActivities(scoped, PackageManager.MATCH_ALL)
        } catch (_: Exception) {
            emptyList()
        }
        return matches.firstOrNull { info ->
            val resolvedPkg = info.activityInfo?.packageName?.trim().orEmpty()
            isExportedUpiHandler(
                packageName = resolvedPkg,
                exported = info.activityInfo?.exported == true,
                handlesUpiPay = true,
                ownPackage = ownPackage
            ) && resolvedPkg == pkg
        }
    }

    private fun isPackageVisible(pm: PackageManager, pkg: String): Boolean = try {
        @Suppress("DEPRECATION")
        pm.getPackageInfo(pkg, PackageManager.MATCH_ALL)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    } catch (_: Exception) {
        false
    }

    private fun labelOf(pm: PackageManager, info: ResolveInfo, fallback: String): String = try {
        info.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { fallback }
    } catch (_: Exception) {
        fallback
    }

    /**
     * Pure helper: merge the three query sources, dropping blanks, the app itself, and dupes.
     * Order is preserved (primary first), which keeps results deterministic.
     */
    internal fun mergeUpiPackages(
        primary: Iterable<String>,
        secondary: Iterable<String>,
        explicit: Iterable<String>,
        ownPackage: String = ""
    ): List<String> {
        val merged = LinkedHashSet<String>()
        for (pkg in primary + secondary + explicit) {
            val trimmed = pkg.trim()
            if (trimmed.isEmpty() || trimmed == ownPackage) continue
            merged.add(trimmed)
        }
        return merged.toList()
    }

    /**
     * Pure helper for the strict filter applied to every ResolveInfo before it reaches the UI.
     */
    internal fun isExportedUpiHandler(
        packageName: String,
        exported: Boolean,
        handlesUpiPay: Boolean,
        ownPackage: String = ""
    ): Boolean {
        val pkg = packageName.trim()
        return exported && handlesUpiPay && pkg.isNotEmpty() && pkg != ownPackage
    }
}
