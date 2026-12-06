package io.github.immaghzbad.aetherst.shared.data

import io.github.immaghzbad.aetherst.shared.model.*
import io.github.immaghzbad.aetherst.platform.Settings
import io.github.immaghzbad.aetherst.platform.isWindows
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class AetherConfigRepository private constructor(private val settings: Settings) {
    // Declared before _config: loadConfig() sets it while _config is being initialised.
    private var flagshipMigrationPending = false
    private var pureLinkMigrationPending = false

    private val _config = MutableStateFlow(loadConfig())
    val config: StateFlow<AetherConfig> = _config.asStateFlow()

    private val _isOnboardingComplete = MutableStateFlow(value = settings.getBoolean("onboarding_complete", false))
    val isOnboardingComplete: StateFlow<Boolean> = _isOnboardingComplete.asStateFlow()

    companion object {
        @Volatile
        private var INSTANCE: AetherConfigRepository? = null

        fun getInstance(settings: Settings): AetherConfigRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AetherConfigRepository(settings).also { INSTANCE = it }
            }
        }
    }

    init {
        LogRepository.currentAppLogLevel = _config.value.appLogLevel
        LogRepository.currentCoreLogLevel = _config.value.coreLogLevel
        PsiphonEgressRegistry.setAvailableRegions(loadCachedEgressRegions())
        if (flagshipMigrationPending) {
            flagshipMigrationPending = false
            LogRepository.i("Upgrading configuration profile to flagship (ultimate)")
            applyPreset("ultimate")
        }
        if (pureLinkMigrationPending) {
            pureLinkMigrationPending = false
            val cfg = _config.value
            if (cfg.psiphonEnabled || cfg.psiphonOnly || !cfg.lastResortFallback) {
                LogRepository.i("Upgrading to the two-layer link: Cloudflare tunnel inside Psiphon, single-layer as automatic fallback")
                val upgraded = enforceWireGuardConstraints(cfg.copy(psiphonEnabled = false, psiphonOnly = false, lastResortFallback = true, dualLayer = true))
                saveToSettings("", upgraded)
                saveToSettings("manual_", upgraded)
                _config.value = upgraded
            } else {
                LogRepository.i("Two-layer link profile already in place (direct ${cfg.protocol} inside Psiphon, single-layer as fallback)")
            }
        }
    }

    private fun loadCachedEgressRegions(): List<String> {
        val defaultRegions = listOf("AT", "AU", "BE", "BR", "CA", "CH", "CZ", "DE", "DK", "ES", "FI", "FR", "GB", "ID", "IE", "IN", "IT", "JP", "NL", "NO", "PL", "RO", "RS", "SE", "SG", "US")
        val cached = settings.getString("psiphon_egress_regions_cache", "")
            .split(",")
            .map { it.trim().uppercase() }
            .filter { it.matches(Regex("^[A-Z]{2}$")) }
            .distinct()
        return if (cached.isEmpty()) defaultRegions else (defaultRegions + cached).distinct().sorted()
    }

    fun cacheEgressRegions(regions: List<String>) {
        val defaultRegions = listOf("AT", "AU", "BE", "BR", "CA", "CH", "CZ", "DE", "DK", "ES", "FI", "FR", "GB", "ID", "IE", "IN", "IT", "JP", "NL", "NO", "PL", "RO", "RS", "SE", "SG", "US")
        val existing = settings.getString("psiphon_egress_regions_cache", "").split(",").map { it.trim().uppercase() }.filter { it.matches(Regex("^[A-Z]{2}$")) }
        val normalized = (defaultRegions + existing + regions.map { it.trim().uppercase() }.filter { it.matches(Regex("^[A-Z]{2}$")) }).distinct().sorted()
        settings.putString("psiphon_egress_regions_cache", normalized.joinToString(","))
        PsiphonEgressRegistry.setAvailableRegions(normalized)
    }

    private fun loadConfig(): AetherConfig {
        migrateCoreLoggingDefault()
        migrateFlagshipPreset()
        migratePureLink()
        return normalizeStrategy(readFromSettings(""))
    }

    /** One-time upgrade to the flagship profile for installs still on the default profile. */
    private fun migrateFlagshipPreset() {
        if (settings.getBoolean("flagship_preset_v1", false)) return
        settings.putBoolean("flagship_preset_v1", true)
        val stored = settings.getString("preset_id", "")
        if (stored.isEmpty() || stored == "turbo" || stored == "custom") flagshipMigrationPending = true
    }

    /**
     * One-time move to the two-layer link (v7): Psiphon is no longer "last resort only"; it becomes the inner
     * road of the Cloudflare tunnel. Psiphon-only stays off, and the single-layer link remains the automatic
     * fallback. Users coming from the pure-link profile (v6) keep a pure single-layer config except that the
     * two-layer flag turns on.
     */
    private fun migratePureLink() {
        if (settings.getBoolean("two_layer_v7", false)) return
        settings.putBoolean("two_layer_v7", true)
        settings.putBoolean("pure_link_v6", true)
        pureLinkMigrationPending = true
    }

    private fun migrateCoreLoggingDefault() {
        if (settings.getBoolean("core_logging_default_v2", false)) return
        val current = settings.getString("core_log_level", "")
        val manual = settings.getString("manual_core_log_level", "")

        if (current.isEmpty() || (current == AetherLogLevel.OFF.name)) {
            settings.putString("core_log_level", AetherLogLevel.INFO.name)
        }
        if (manual.isEmpty() || (manual == AetherLogLevel.OFF.name)) {
            settings.putString("manual_core_log_level", AetherLogLevel.INFO.name)
        }
        settings.putBoolean("core_logging_default_v2", true)
    }

    private fun loadManualConfig(): AetherConfig {
        return normalizeStrategy(readFromSettings("manual_"))
    }

    private fun readFromSettings(prefix: String): AetherConfig {
        val protocolStr = settings.getString("$prefixprotocol", AetherProtocol.MASQUE.name)
        val noiseStr = settings.getString("$prefixnoise", AetherNoise.FIREWALL.name)
        val scanModeStr = settings.getString("$prefixscan_mode", AetherScanMode.BALANCED.name)
        val ipModeStr = settings.getString("$prefixip_mode", AetherIpMode.AUTO.name)
        val appLogLevelStr = settings.getString("$prefixapp_log_level", AetherLogLevel.INFO.name)
        val coreLogLevelStr = settings.getString("$prefixcore_log_level", AetherLogLevel.INFO.name)
        val perfProfileStr = settings.getString("$prefixperf_profile", AetherPerfProfile.AUTO.name)
        val connectionModeStr = settings.getString("$prefixconnection_mode", "")
        val legacyProxyOnly = settings.getBoolean("$prefixproxy_only", false)

        val connectionMode = if (connectionModeStr.isNotEmpty()) {
            runCatching { ConnectionMode.valueOf(connectionModeStr) }.getOrDefault(ConnectionMode.TUNNEL)
        } else {
            if (legacyProxyOnly) ConnectionMode.PROXY_ONLY else if (isWindows) ConnectionMode.SYSTEM_PROXY else ConnectionMode.TUNNEL
        }

        val protocol = runCatching { AetherProtocol.valueOf(protocolStr) }.getOrDefault(AetherProtocol.MASQUE)
        val finalConnectionMode = connectionMode

        val presetId = settings.getString("$prefixpreset_id", "custom")
        val socksHost = settings.getString("$prefixsocks_host", "127.0.0.1")
        val cleanHost = if (socksHost == "198.18.0.1") "127.0.0.1" else socksHost

        return AetherConfig(
            presetId = presetId,
            protocol = protocol,
            noise = runCatching { AetherNoise.valueOf(noiseStr) }.getOrDefault(AetherNoise.FIREWALL),
            scanMode = runCatching { AetherScanMode.valueOf(scanModeStr) }.getOrDefault(AetherScanMode.BALANCED),
            ipMode = runCatching { AetherIpMode.valueOf(ipModeStr) }.getOrDefault(AetherIpMode.AUTO),
            echEnabled = settings.getBoolean("$prefixech_enabled", false),
            httpProxyEnabled = settings.getBoolean("$prefixhttp_proxy_enabled", false),
            perfProfile = runCatching { AetherPerfProfile.valueOf(perfProfileStr) }.getOrDefault(AetherPerfProfile.AUTO),
            h2Mode = settings.getBoolean("$prefixh2_mode", true),
            h2Fragment = settings.getBoolean("$prefixh2_fragment", false),
            fragmentSize = settings.getString("$prefixfragment_size", "16-32"),
            fragmentDelay = settings.getString("$prefixfragment_delay", "2-10"),
            noDataCheck = settings.getBoolean("$prefixno_data_check", false),
            quickReconnect = settings.getBoolean("$prefixquick_reconnect", true),
            socksHost = cleanHost,
            socksPort = settings.getString("$prefixsocks_port", "1819"),
            httpPort = settings.getString("$prefixhttp_port", "1820"),
            appLogLevel = runCatching { AetherLogLevel.valueOf(appLogLevelStr) }.getOrDefault(AetherLogLevel.INFO),
            coreLogLevel = runCatching { AetherLogLevel.valueOf(coreLogLevelStr) }.getOrDefault(AetherLogLevel.INFO),
            peer = settings.getString("$prefixpeer", ""),
            wgPeer = settings.getString("$prefixwg_peer", ""),
            wiwOuter = settings.getString("$prefixwiw_outer", ""),
            wiwInner = settings.getString("$prefixwiw_inner", ""),
            wiwScan = settings.getBoolean("$prefixwiw_scan", true),
            masqueMtu = settings.getInt("$prefixmasque_mtu", 0),
            netstackTcpRx = settings.getInt("$prefixnetstack_tcp_rx", 0),
            netstackTcpTx = settings.getInt("$prefixnetstack_tcp_tx", 0),
            keepaliveEnabled = settings.getBoolean("$prefixkeepalive_enabled", true),
            keepalive = settings.getInt("$prefixkeepalive", 5),
            validateSecs = settings.getInt("$prefixvalidate_secs", 10),
            reconnectSecs = settings.getInt("$prefixreconnect_secs", 2),
            wgEndpointCooldownSecs = settings.getInt("$prefixwg_endpoint_cooldown_secs", 300),
            noProfileRetry = settings.getBoolean("$prefixno_profile_retry", false),
            tlsGroups = settings.getString("$prefixtls_groups", ""),
            mtu = settings.getInt("$prefixmtu", 1100),
            connectionMode = finalConnectionMode,
            routingRules = settings.getString("$prefixrouting_rules", "").let {
                if (it.isEmpty()) emptyList() else runCatching { Json.decodeFromString<List<RoutingRule>>(it) }.getOrDefault(emptyList())
            },
            teamName = settings.getString("$prefixteam_name", ""),
            accessEmail = settings.getString("$prefixaccess_email", ""),
            accessId = settings.getString("$prefixaccess_id", ""),
            accessSecret = settings.getString("$prefixaccess_secret", ""),
            accessToken = settings.getString("$prefixaccess_token", ""),
            useGateway = settings.getBoolean("$prefixuse_gateway", false),
            smartReconnect = settings.getBoolean("$prefixsmart_reconnect", true),
            reconnectRetryLimit = settings.getInt("$prefixreconnect_retry_limit", 20),
            dnsEnabled = settings.getBoolean("$prefixdns_enabled", false),
            dnsList = settings.getString("$prefixdns_list", "1.1.1.1,2606:4700:4700::1111"),
            shareHotspot = settings.getBoolean("$prefixshare_hotspot", false),
            upstreamProxy = settings.getString("$prefixupstream_proxy", ""),
            upstreamProxyEnabled = settings.getBoolean("$prefixupstream_proxy_enabled", false),
            routeSniffing = settings.getBoolean("$prefixroute_sniffing", true),
            sniffingTimeoutMs = settings.getInt("$prefixsniffing_timeout_ms", 100),
            reprovision = settings.getBoolean("$prefixreprovision", true),
            hevLogLevel = sanitizeHevLogLevel(settings.getString("$prefixhev_log_level", "warn")),
            hevConnectTimeoutMs = settings.getInt("$prefixhev_connect_timeout_ms", 3000),
            hevReadWriteTimeoutMs = settings.getInt("$prefixhev_read_write_timeout_ms", 60000),
            hevMaxSessionCount = settings.getInt("$prefixhev_max_session_count", 0),
            hevMapdnsCacheSize = settings.getInt("$prefixhev_mapdns_cache_size", 10000),
            hevUdpMode = sanitizeHevUdpMode(settings.getString("$prefixhev_udp_mode", "udp")),
            cloakEnabled = settings.getBoolean("$prefixcloak_enabled", false),
            cloakSniList = settings.getString("$prefixcloak_sni_list", "www.hcaptcha.com,www.speedtest.net,www.bing.com"),
            cloakTtlList = settings.getString("$prefixcloak_ttl_list", "4,5,6,8"),
            cloakJitterMin = settings.getInt("$prefixcloak_jitter_min", 20),
            cloakJitterMax = settings.getInt("$prefixcloak_jitter_max", 80),
            cloakFragment = settings.getBoolean("$prefixcloak_fragment", false),
            cloakAdaptive = settings.getBoolean("$prefixcloak_adaptive", true),
            cloakFallbackPorts = settings.getString("$prefixcloak_fallback_ports", "443,2053,2083,2087,2096,8443"),
            cloakLogLevel = sanitizeHevLogLevel(settings.getString("$prefixcloak_log_level", "info")),
            cloakRandomizeSniCase = settings.getBoolean("$prefixcloak_randomize_sni_case", false),
            psiphonEnabled = settings.getBoolean("$prefixpsiphon_enabled", false),
            psiphonChainOuter = settings.getString("$prefixpsiphon_chain_outer", "masque"),
            psiphonSocksPort = settings.getString("$prefixpsiphon_socks_port", "3080"),
            psiphonEgressRegion = sanitizePsiphonEgressRegion(settings.getString("$prefixpsiphon_egress_region", "")),
            psiphonChainMode = sanitizePsiphonChainMode(settings.getString("$prefixpsiphon_chain_mode", "AUTO")),
            psiphonMasqueOrder = settings.getString("$prefixpsiphon_masque_order", "auto"),
            psiphonViaAether = settings.getBoolean("$prefixpsiphon_via_aether", true),
            psiphonOnly = settings.getBoolean("$prefixpsiphon_only", false),
            chainProvider = sanitizeChainProvider(settings.getString("$prefixchain_provider", "PSIPHON")),
            torEnabled = settings.getBoolean("$prefixtor_enabled", false),
            torMode = sanitizeTorMode(settings.getString("$prefixtor_mode", "TOR")),
            torBindPort = settings.getString("$prefixtor_bind_port", "3081"),
            torBridgesMode = sanitizeTorBridgesMode(settings.getString("$prefixtor_bridges_mode", "auto")),
            torBridgeLines = settings.getString("$prefixtor_bridge_lines", ""),
            torPtDir = settings.getString("$prefixtor_pt_dir", ""),
            torPtBinaries = settings.getString("$prefixtor_pt_binaries", ""),
            torCountry = sanitizeTorCountry(settings.getString("$prefixtor_country", "")),
            mimEnabled = settings.getBoolean("$prefixmim_enabled", false),
            mimOuter = settings.getString("$prefixmim_outer", ""),
            mimInner = settings.getString("$prefixmim_inner", ""),
            mimScan = settings.getBoolean("$prefixmim_scan", true),
            quicV2Probe = settings.getBoolean("$prefixquic_v2_probe", true),
            firewallMark = settings.getString("$prefixfirewall_mark", ""),
            halfCloseSecs = settings.getInt("$prefixhalf_close_secs", 0),
            tcpKeepaliveSecs = settings.getInt("$prefixtcp_keepalive_secs", 0),
            tcpConnectSecs = settings.getInt("$prefixtcp_connect_secs", 0),
            maxClients = settings.getInt("$prefixmax_clients", 0),
            pingUrl = sanitizePingUrl(settings.getString("$prefixping_url", "https://www.gstatic.com/generate_204")),
            ipInfoProvider = sanitizeIpInfoProvider(settings.getString("$prefixip_info_provider", "AUTO")),
            ztStaySignedIn = settings.getBoolean("$prefixzt_stay_signed_in", true),
            ztTokenExpiry = settings.getString("$prefixzt_token_expiry", "0").toLongOrNull() ?: 0,
            connectButtonStyle = sanitizeConnectButtonStyle(settings.getString("$prefixconnect_button_style", "swipe")),
            appLanguage = sanitizeAppLanguage(settings.getString("$prefixapp_language", "auto")),
            ambientBackground = settings.getBoolean("$prefixambient_background", true),
            instantConnect = settings.getBoolean("$prefixinstant_connect", true),
            turboConnect = settings.getBoolean("$prefixturbo_connect", false),
            bestConnectionEnabled = settings.getBoolean("$prefixbest_connection_enabled", false),
            // 30 min / 1 h are the offered intervals; an older 3/5/10 min setting moves up to 30 min (the agent now
            // covers the fast reaction, the interval is only the calm scheduled look).
            bestConnectionIntervalMin = (settings.getString("$prefixbest_connection_interval_min", "30").toIntOrNull() ?: 30).coerceIn(30, 60),
            lastResortFallback = settings.getBoolean("$prefixlast_resort_fallback", true),
            dualLayer = settings.getBoolean("$prefixdual_layer", true),
            smartChainEgress = settings.getBoolean("$prefixsmart_chain_egress", true),
            tunnelAllApps = settings.getBoolean("$prefixtunnel_all_apps", true),
            iranBypass = settings.getBoolean("$prefixiran_bypass", true),
            iranBypassApps = settings.getBoolean("$prefixiran_bypass_apps", true),
            iranBypassAutoApps = settings.getBoolean("$prefixiran_bypass_auto_apps", true),
            iranCustomDomains = settings.getStringSet("$prefixiran_custom_domains", emptySet()),
            iranCustomApps = settings.getStringSet("$prefixiran_custom_apps", emptySet()),
            excludedPackages = settings.getStringSet("$prefixexcluded_packages", emptySet()),
            blockedPackages = settings.getStringSet("$prefixblocked_packages", emptySet()),
            tunneledPackages = settings.getStringSet("$prefixtunneled_packages", emptySet()),
        ).let { enforceWireGuardConstraints(it) }
    }

    private fun sanitizeHevLogLevel(value: String): String {
        return if (value in setOf("error", "warn", "info", "debug")) value else "warn"
    }

    private fun sanitizeHevUdpMode(value: String): String {
        val v = value.lowercase().trim()
        return if (v in setOf("udp", "icmp", "off", "false")) v else "udp"
    }

    private fun enforceWireGuardConstraints(cfg: AetherConfig): AetherConfig {
        var out = cfg
        if (out.chainProvider == ChainProvider.TOR && out.psiphonEnabled) {
            out = out.copy(psiphonEnabled = false)
        }
        if (out.chainProvider == ChainProvider.PSIPHON && out.torEnabled) {
            out = out.copy(torEnabled = false)
        }
        if (out.psiphonEnabled && !out.httpProxyEnabled) {
            out = out.copy(httpProxyEnabled = true)
        }
        if (out.torEnabled && !out.httpProxyEnabled) {
            out = out.copy(httpProxyEnabled = true)
        }
        if ((out.psiphonChainOuter == "wg" || out.psiphonChainOuter == "gool") && out.psiphonChainMode == PsiphonChainMode.FALLBACK) {
            out = out.copy(psiphonChainMode = PsiphonChainMode.AUTO)
        }
        return out
    }

    private fun sanitizePingUrl(value: String): String {
        val v = value.trim()
        if (v.isEmpty()) return "https://www.gstatic.com/generate_204"
        val lower = v.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return "https://www.gstatic.com/generate_204"
        val withoutScheme = v.substringAfter("://")
        val hostPart = withoutScheme.substringBefore("/").substringBefore(":")
        if (hostPart.isBlank() || !hostPart.contains(".")) return "https://www.gstatic.com/generate_204"
        return v
    }

    private fun sanitizePsiphonEgressRegion(value: String): String {
        val v = value.trim().uppercase()
        return if (v.isEmpty() || v.matches(Regex("^[A-Z]{2}$"))) v else ""
    }

    private fun sanitizeConnectButtonStyle(value: String): String {
        val v = value.trim().lowercase()
        return if (v == "capsule" || v == "swipe") v else "swipe"
    }

    private fun sanitizeAppLanguage(value: String): String {
        val v = value.trim().lowercase()
        return if (v == "auto" || v == "fa" || v == "en") v else "auto"
    }

    private fun sanitizePsiphonChainMode(value: String): PsiphonChainMode {
        return try { PsiphonChainMode.valueOf(value.uppercase()) } catch (_: Exception) { PsiphonChainMode.AUTO }
    }

    private fun sanitizeChainProvider(value: String): ChainProvider {
        return try { ChainProvider.valueOf(value.uppercase()) } catch (_: Exception) { ChainProvider.PSIPHON }
    }

    private fun sanitizeTorMode(value: String): TorMode {
        return try { TorMode.valueOf(value.uppercase()) } catch (_: Exception) { TorMode.TOR }
    }

    private fun sanitizeIpInfoProvider(value: String): IpInfoProvider {
        return try { IpInfoProvider.valueOf(value.uppercase()) } catch (_: Exception) { IpInfoProvider.AUTO }
    }

    private fun sanitizeTorBridgesMode(value: String): String {
        val v = value.trim().lowercase()
        return if (v == "force" || v == "off" || v == "manual") v else "auto"
    }

    private fun sanitizeTorCountry(value: String): String {
        val v = value.trim().lowercase()
        return if (v.isEmpty() || v.matches(Regex("^[a-z]{2}$"))) v else ""
    }

    /** Turbo and strong are one choice: a config with both on (an older build, or two controls racing) resolves to turbo. */
    private fun normalizeStrategy(cfg: AetherConfig): AetherConfig {
        if (!cfg.turboConnect || !cfg.bestConnectionEnabled) return cfg
        LogRepository.i("[Config] turbo and strong connection were both on -> turbo (one connect strategy at a time)")
        return cfg.copy(bestConnectionEnabled = false)
    }

    fun updateConfig(newConfig: AetherConfig) {
        val oldConfig = _config.value
        val sanitized = normalizeStrategy(newConfig)
        var manualConfig = enforceWireGuardConstraints(sanitized.copy(presetId = "custom"))

        val finalConfig = if (oldConfig.protocol != manualConfig.protocol) {
            saveProtocolSettings(oldConfig)
            loadProtocolSettings(manualConfig.protocol, manualConfig)
        } else {
            saveProtocolSettings(manualConfig)
            manualConfig
        }

        saveToSettings("", finalConfig)
        saveToSettings("manual_", finalConfig)
        LogRepository.currentAppLogLevel = finalConfig.appLogLevel
        LogRepository.currentCoreLogLevel = finalConfig.coreLogLevel
        _config.value = finalConfig
    }

    fun applyDetectedConfig(newConfig: AetherConfig) {
        val oldConfig = _config.value
        var manualConfig = enforceWireGuardConstraints(normalizeStrategy(newConfig).copy(presetId = "custom"))

        if (oldConfig.protocol != manualConfig.protocol) {
            saveProtocolSettings(oldConfig)
        }
        saveProtocolSettings(manualConfig)

        saveToSettings("", manualConfig)
        saveToSettings("manual_", manualConfig)
        LogRepository.currentAppLogLevel = manualConfig.appLogLevel
        LogRepository.currentCoreLogLevel = manualConfig.coreLogLevel
        _config.value = manualConfig
    }

    fun setOnboardingComplete(complete: Boolean) {
        settings.putBoolean("onboarding_complete", complete)
        _isOnboardingComplete.value = complete
    }

    fun getOnboardingStep(): OnboardingStep {
        val name = settings.getString("onboarding_step_name", OnboardingStep.WELCOME.name)
        return try { OnboardingStep.valueOf(name) } catch (_: Exception) { OnboardingStep.WELCOME }
    }

    fun setOnboardingStep(step: OnboardingStep) {
        settings.putString("onboarding_step_name", step.name)
    }

    private fun saveToSettings(prefix: String, cfg: AetherConfig) {
        settings.putString("$prefixpreset_id", cfg.presetId)
        settings.putString("$prefixprotocol", cfg.protocol.name)
        settings.putString("$prefixnoise", cfg.noise.name)
        settings.putString("$prefixscan_mode", cfg.scanMode.name)
        settings.putString("$prefixip_mode", cfg.ipMode.name)
        settings.putBoolean("$prefixech_enabled", cfg.echEnabled)
        settings.putBoolean("$prefixhttp_proxy_enabled", cfg.httpProxyEnabled)
        settings.putString("$prefixperf_profile", cfg.perfProfile.name)
        settings.putBoolean("$prefixh2_mode", cfg.h2Mode)
        settings.putBoolean("$prefixh2_fragment", cfg.h2Fragment)
        settings.putString("$prefixfragment_size", cfg.fragmentSize)
        settings.putString("$prefixfragment_delay", cfg.fragmentDelay)
        settings.putBoolean("$prefixno_data_check", cfg.noDataCheck)
        settings.putBoolean("$prefixquick_reconnect", cfg.quickReconnect)
        settings.putString("$prefixsocks_host", cfg.socksHost)
        settings.putString("$prefixsocks_port", cfg.socksPort)
        settings.putString("$prefixhttp_port", cfg.httpPort)
        settings.putString("$prefixapp_log_level", cfg.appLogLevel.name)
        settings.putString("$prefixcore_log_level", cfg.coreLogLevel.name)
        settings.putString("$prefixpeer", cfg.peer)
        settings.putString("$prefixwg_peer", cfg.wgPeer)
        settings.putString("$prefixwiw_outer", cfg.wiwOuter)
        settings.putString("$prefixwiw_inner", cfg.wiwInner)
        settings.putBoolean("$prefixwiw_scan", cfg.wiwScan)
        settings.putInt("$prefixmasque_mtu", cfg.masqueMtu.coerceIn(0, 9000))
        settings.putInt("$prefixnetstack_tcp_rx", cfg.netstackTcpRx.coerceIn(0, 67108864))
        settings.putInt("$prefixnetstack_tcp_tx", cfg.netstackTcpTx.coerceIn(0, 67108864))
        settings.putBoolean("$prefixkeepalive_enabled", cfg.keepaliveEnabled)
        settings.putInt("$prefixkeepalive", cfg.keepalive)
        settings.putInt("$prefixvalidate_secs", cfg.validateSecs)
        settings.putInt("$prefixreconnect_secs", cfg.reconnectSecs)
        settings.putInt("$prefixwg_endpoint_cooldown_secs", cfg.wgEndpointCooldownSecs)
        settings.putBoolean("$prefixno_profile_retry", cfg.noProfileRetry)
        settings.putString("$prefixtls_groups", cfg.tlsGroups)
        settings.putInt("$prefixmtu", cfg.mtu)
        settings.putString("$prefixconnection_mode", cfg.connectionMode.name)
        settings.putString("$prefixrouting_rules", Json.encodeToString(cfg.routingRules))
        settings.putString("$prefixteam_name", cfg.teamName)
        settings.putString("$prefixaccess_email", cfg.accessEmail)
        settings.putString("$prefixaccess_id", cfg.accessId)
        settings.putString("$prefixaccess_secret", cfg.accessSecret)
        settings.putString("$prefixaccess_token", cfg.accessToken)
        settings.putBoolean("$prefixuse_gateway", cfg.useGateway)
        settings.putBoolean("$prefixsmart_reconnect", cfg.smartReconnect)
        settings.putInt("$prefixreconnect_retry_limit", cfg.reconnectRetryLimit)
        settings.putBoolean("$prefixdns_enabled", cfg.dnsEnabled)
        settings.putString("$prefixdns_list", cfg.dnsList)
        settings.putBoolean("$prefixshare_hotspot", cfg.shareHotspot)
        settings.putString("$prefixupstream_proxy", cfg.upstreamProxy)
        settings.putBoolean("$prefixupstream_proxy_enabled", cfg.upstreamProxyEnabled)
        settings.putBoolean("$prefixroute_sniffing", cfg.routeSniffing)
        settings.putInt("$prefixsniffing_timeout_ms", cfg.sniffingTimeoutMs)
        settings.putBoolean("$prefixreprovision", cfg.reprovision)
        settings.putString("$prefixhev_log_level", sanitizeHevLogLevel(cfg.hevLogLevel))
        settings.putInt("$prefixhev_connect_timeout_ms", cfg.hevConnectTimeoutMs.coerceIn(500, 120000))
        settings.putInt("$prefixhev_read_write_timeout_ms", cfg.hevReadWriteTimeoutMs.coerceIn(1000, 600000))
        settings.putInt("$prefixhev_max_session_count", cfg.hevMaxSessionCount.coerceIn(0, 200000))
        settings.putInt("$prefixhev_mapdns_cache_size", cfg.hevMapdnsCacheSize.coerceIn(100, 1000000))
        settings.putString("$prefixhev_udp_mode", sanitizeHevUdpMode(cfg.hevUdpMode))
        settings.putBoolean("$prefixcloak_enabled", cfg.cloakEnabled)
        settings.putString("$prefixcloak_sni_list", cfg.cloakSniList)
        settings.putString("$prefixcloak_ttl_list", cfg.cloakTtlList)
        settings.putInt("$prefixcloak_jitter_min", cfg.cloakJitterMin.coerceIn(5, 500))
        settings.putInt("$prefixcloak_jitter_max", cfg.cloakJitterMax.coerceIn(10, 1000))
        settings.putBoolean("$prefixcloak_fragment", cfg.cloakFragment)
        settings.putBoolean("$prefixcloak_adaptive", cfg.cloakAdaptive)
        settings.putString("$prefixcloak_fallback_ports", cfg.cloakFallbackPorts)
        settings.putString("$prefixcloak_log_level", sanitizeHevLogLevel(cfg.cloakLogLevel))
        settings.putBoolean("$prefixcloak_randomize_sni_case", cfg.cloakRandomizeSniCase)
        settings.putBoolean("$prefixpsiphon_enabled", cfg.psiphonEnabled)
        settings.putString("$prefixpsiphon_chain_outer", cfg.psiphonChainOuter)
        settings.putString("$prefixpsiphon_socks_port", cfg.psiphonSocksPort)
        settings.putString("$prefixpsiphon_egress_region", sanitizePsiphonEgressRegion(cfg.psiphonEgressRegion))
        settings.putString("$prefixpsiphon_chain_mode", cfg.psiphonChainMode.name)
        settings.putString("$prefixpsiphon_masque_order", cfg.psiphonMasqueOrder)
        settings.putBoolean("$prefixpsiphon_via_aether", cfg.psiphonViaAether)
        settings.putBoolean("$prefixpsiphon_only", cfg.psiphonOnly)
        settings.putString("$prefixchain_provider", cfg.chainProvider.name)
        settings.putBoolean("$prefixtor_enabled", cfg.torEnabled)
        settings.putString("$prefixtor_mode", cfg.torMode.name)
        settings.putString("$prefixtor_bind_port", cfg.torBindPort)
        settings.putString("$prefixtor_bridges_mode", sanitizeTorBridgesMode(cfg.torBridgesMode))
        settings.putString("$prefixtor_bridge_lines", cfg.torBridgeLines)
        settings.putString("$prefixtor_pt_dir", cfg.torPtDir)
        settings.putString("$prefixtor_pt_binaries", cfg.torPtBinaries)
        settings.putString("$prefixtor_country", sanitizeTorCountry(cfg.torCountry))
        settings.putBoolean("$prefixmim_enabled", cfg.mimEnabled)
        settings.putString("$prefixmim_outer", cfg.mimOuter)
        settings.putString("$prefixmim_inner", cfg.mimInner)
        settings.putBoolean("$prefixmim_scan", cfg.mimScan)
        settings.putBoolean("$prefixquic_v2_probe", cfg.quicV2Probe)
        settings.putString("$prefixfirewall_mark", cfg.firewallMark)
        settings.putInt("$prefixhalf_close_secs", cfg.halfCloseSecs.coerceIn(0, 3600))
        settings.putInt("$prefixtcp_keepalive_secs", cfg.tcpKeepaliveSecs.coerceIn(0, 3600))
        settings.putInt("$prefixtcp_connect_secs", cfg.tcpConnectSecs.coerceIn(0, 600))
        settings.putInt("$prefixmax_clients", cfg.maxClients.coerceIn(0, 65536))
        settings.putString("$prefixping_url", sanitizePingUrl(cfg.pingUrl))
        settings.putString("$prefixip_info_provider", cfg.ipInfoProvider.name)
        settings.putBoolean("$prefixzt_stay_signed_in", cfg.ztStaySignedIn)
        settings.putString("$prefixzt_token_expiry", cfg.ztTokenExpiry.toString())
        settings.putString("$prefixconnect_button_style", sanitizeConnectButtonStyle(cfg.connectButtonStyle))
        settings.putString("$prefixapp_language", sanitizeAppLanguage(cfg.appLanguage))
        settings.putBoolean("$prefixambient_background", cfg.ambientBackground)
        settings.putBoolean("$prefixinstant_connect", cfg.instantConnect)
        settings.putBoolean("$prefixturbo_connect", cfg.turboConnect)
        settings.putBoolean("$prefixbest_connection_enabled", cfg.bestConnectionEnabled)
        settings.putString("$prefixbest_connection_interval_min", cfg.bestConnectionIntervalMin.toString())
        settings.putBoolean("$prefixlast_resort_fallback", cfg.lastResortFallback)
        settings.putBoolean("$prefixdual_layer", cfg.dualLayer)
        settings.putBoolean("$prefixsmart_chain_egress", cfg.smartChainEgress)
        settings.putBoolean("$prefixtunnel_all_apps", cfg.tunnelAllApps)
        settings.putBoolean("$prefixiran_bypass", cfg.iranBypass)
        settings.putBoolean("$prefixiran_bypass_apps", cfg.iranBypassApps)
        settings.putBoolean("$prefixiran_bypass_auto_apps", cfg.iranBypassAutoApps)
        settings.putStringSet("$prefixiran_custom_domains", cfg.iranCustomDomains)
        settings.putStringSet("$prefixiran_custom_apps", cfg.iranCustomApps)
        settings.putStringSet("$prefixexcluded_packages", cfg.excludedPackages)
        settings.putStringSet("$prefixblocked_packages", cfg.blockedPackages)
        settings.putStringSet("$prefixtunneled_packages", cfg.tunneledPackages)
    }

    fun resetToDefaults() {
        val defaultConfig = AetherConfig()
        updateConfig(defaultConfig)
        LogRepository.i("System reset: All settings restored to factory defaults")
    }

    fun getFullConfigJson(): String {
        val sanitized = _config.value.copy(
            excludedPackages = emptySet(),
            blockedPackages = emptySet(),
            tunneledPackages = emptySet(),
            routingRules = emptyList()
        )
        return Json.encodeToString(sanitized)
    }

    fun restoreFullConfig(json: String): Boolean {
        return try {
            val restored = Json.decodeFromString<AetherConfig>(json).copy(
                excludedPackages = emptySet(),
                blockedPackages = emptySet(),
                tunneledPackages = emptySet(),
                routingRules = emptyList()
            )
            updateConfig(restored)
            LogRepository.i("Full configuration restored from backup")
            true
        } catch (_: Exception) {
            false
        }
    }

    fun applyPreset(presetId: String) {
        val current = _config.value
        if (presetId == "custom") {
            val manualRaw = loadManualConfig()
            if (current.protocol != manualRaw.protocol) {
                saveProtocolSettings(current)
            }
            val manual = enforceWireGuardConstraints(manualRaw)
            saveToSettings("", manual)
            saveProtocolSettings(manual)
            LogRepository.i("Configuration profile applied: custom")
            LogRepository.currentAppLogLevel = manual.appLogLevel
            LogRepository.currentCoreLogLevel = manual.coreLogLevel
            _config.value = manual
            return
        }
        val targetProtocol = when (presetId) {
            // The flagship profile rides on WireGuard: lowest latency and strongest link of the WARP transports.
            "ultimate" -> AetherProtocol.WG
            "turbo", "thorough" -> AetherProtocol.MASQUE
            "stealth" -> AetherProtocol.GOOL
            "ironclad" -> AetherProtocol.WG
            else -> return
        }
        if (current.protocol != targetProtocol) {
            saveProtocolSettings(current)
        }
        val base = loadProtocolSettings(targetProtocol, current)
        var updated = when (presetId) {
            "ultimate" -> base.copy(
                presetId = "ultimate",
                // Flagship = pure WireGuard: no chain in front, no TLS fragmenting, turbo scan that reuses the
                // last good edge, and Psiphon only as the automatic last resort when the direct link fails.
                protocol = AetherProtocol.WG,
                noise = AetherNoise.BALANCED,
                scanMode = AetherScanMode.TURBO,
                // "auto" is the balanced tier on a phone (the runner maps it); "high" was the desktop-sized
                // tier (2 MB TCP buffers and a 7 MB socket buffer per core, times every probe core of a search)
                // for a ceiling no WARP edge on these carriers comes near.
                perfProfile = AetherPerfProfile.AUTO,
                echEnabled = false,
                httpProxyEnabled = false,
                h2Mode = true,
                h2Fragment = false,
                noDataCheck = false,
                tlsGroups = "",
                fragmentSize = "16-32",
                fragmentDelay = "2-10",
                quickReconnect = true,
                smartReconnect = true,
                reconnectRetryLimit = 30,
                keepaliveEnabled = true,
                keepalive = 25,
                validateSecs = 6,
                reconnectSecs = 2,
                quicV2Probe = true,
                cloakEnabled = false,
                mimEnabled = false,
                psiphonEnabled = false,
                psiphonOnly = false,
                lastResortFallback = true,
                dualLayer = true,
                instantConnect = true,
                mtu = 1330,
                connectionMode = ConnectionMode.TUNNEL
            )
            "turbo" -> base.copy(
                presetId = "turbo",
                protocol = AetherProtocol.MASQUE,
                noise = AetherNoise.GFW,
                scanMode = AetherScanMode.TURBO,
                echEnabled = false,
                httpProxyEnabled = false,
                h2Mode = true,
                h2Fragment = false,
                noDataCheck = false,
                tlsGroups = "",
                fragmentSize = "16-32",
                fragmentDelay = "2-10",
                mtu = 1320,
                connectionMode = ConnectionMode.TUNNEL
            )
            "thorough" -> base.copy(
                presetId = "thorough",
                protocol = AetherProtocol.MASQUE,
                noise = AetherNoise.GFW,
                scanMode = AetherScanMode.TURBO,
                echEnabled = false,
                httpProxyEnabled = false,
                h2Mode = true,
                h2Fragment = false,
                noDataCheck = false,
                tlsGroups = "",
                fragmentSize = "16-32",
                fragmentDelay = "2-10",
                mtu = 1320,
                connectionMode = ConnectionMode.TUNNEL
            )
            "stealth" -> base.copy(
                presetId = "stealth",
                protocol = AetherProtocol.GOOL,
                noise = AetherNoise.AGGRESSIVE,
                scanMode = AetherScanMode.STEALTH,
                echEnabled = false,
                httpProxyEnabled = true,
                h2Mode = true,
                h2Fragment = false,
                noDataCheck = false,
                tlsGroups = "",
                fragmentSize = "16-32",
                fragmentDelay = "2-10",
                mtu = 1330,
                connectionMode = ConnectionMode.TUNNEL
            )
            "ironclad" -> base.copy(
                presetId = "ironclad",
                protocol = AetherProtocol.WG,
                noise = AetherNoise.AGGRESSIVE,
                // Fast WireGuard: turbo scan stops at the first answering edge, the saved edge is reused
                // on every later connect, and no TLS fragmenting slows the WARP API calls.
                scanMode = AetherScanMode.TURBO,
                echEnabled = false,
                httpProxyEnabled = true,
                h2Mode = true,
                h2Fragment = false,
                noDataCheck = false,
                tlsGroups = "",
                fragmentSize = "16-32",
                fragmentDelay = "2-10",
                quickReconnect = true,
                smartReconnect = true,
                reconnectRetryLimit = 30,
                keepaliveEnabled = true,
                keepalive = 25,
                validateSecs = 6,
                reconnectSecs = 2,
                quicV2Probe = true,
                // "auto" is the balanced tier on a phone (the runner maps it); "high" was the desktop-sized
                // tier (2 MB TCP buffers and a 7 MB socket buffer per core, times every probe core of a search)
                // for a ceiling no WARP edge on these carriers comes near.
                perfProfile = AetherPerfProfile.AUTO,
                cloakEnabled = false,
                mimEnabled = false,
                mtu = 1330,
                dualLayer = true,
                connectionMode = ConnectionMode.TUNNEL
            )
            else -> current
        }
        updated = enforceWireGuardConstraints(updated)
        LogRepository.i("Configuration profile applied: $presetId")
        saveToSettings("", updated)
        saveProtocolSettings(updated)
        saveToSettings("manual_", updated)
        LogRepository.currentAppLogLevel = updated.appLogLevel
        LogRepository.currentCoreLogLevel = updated.coreLogLevel
        _config.value = updated
    }

    private fun saveProtocolSettings(cfg: AetherConfig) {
        val p = "protocol_${cfg.protocol.name}_"
        settings.putString("$pnoise", cfg.noise.name)
        settings.putString("$pscan_mode", cfg.scanMode.name)
        settings.putString("$pip_mode", cfg.ipMode.name)
        settings.putBoolean("$pech_enabled", cfg.echEnabled)
        settings.putBoolean("$phttp_proxy_enabled", cfg.httpProxyEnabled)
        settings.putBoolean("$ph2_mode", cfg.h2Mode)
        settings.putBoolean("$ph2_fragment", cfg.h2Fragment)
        settings.putString("$pfragment_size", cfg.fragmentSize)
        settings.putString("$pfragment_delay", cfg.fragmentDelay)
        settings.putBoolean("$pno_data_check", cfg.noDataCheck)
        settings.putBoolean("$pquick_reconnect", cfg.quickReconnect)
        settings.putString("$ppeer", cfg.peer)
        settings.putString("$pwg_peer", cfg.wgPeer)
        settings.putString("$pwiw_outer", cfg.wiwOuter)
        settings.putString("$pwiw_inner", cfg.wiwInner)
        settings.putBoolean("$pwiw_scan", cfg.wiwScan)
        settings.putInt("$pmasque_mtu", cfg.masqueMtu.coerceIn(0, 9000))
        settings.putInt("$pnetstack_tcp_rx", cfg.netstackTcpRx.coerceIn(0, 67108864))
        settings.putInt("$pnetstack_tcp_tx", cfg.netstackTcpTx.coerceIn(0, 67108864))
        settings.putBoolean("$pkeepalive_enabled", cfg.keepaliveEnabled)
        settings.putInt("$pkeepalive", cfg.keepalive)
        settings.putInt("$pvalidate_secs", cfg.validateSecs)
        settings.putInt("$preconnect_secs", cfg.reconnectSecs)
        settings.putInt("$pwg_endpoint_cooldown_secs", cfg.wgEndpointCooldownSecs)
        settings.putBoolean("$pno_profile_retry", cfg.noProfileRetry)
        settings.putString("$ptls_groups", cfg.tlsGroups)
        settings.putInt("$pmtu", cfg.mtu)
        settings.putString("$pteam_name", cfg.teamName)
        settings.putString("$paccess_email", cfg.accessEmail)
        settings.putString("$paccess_id", cfg.accessId)
        settings.putString("$paccess_secret", cfg.accessSecret)
        settings.putString("$paccess_token", cfg.accessToken)
        settings.putBoolean("$pzt_stay_signed_in", cfg.ztStaySignedIn)
        settings.putString("$pzt_token_expiry", cfg.ztTokenExpiry.toString())
        settings.putBoolean("$puse_gateway", cfg.useGateway)
        settings.putString("$pupstream_proxy", cfg.upstreamProxy)
        settings.putBoolean("$pupstream_proxy_enabled", cfg.upstreamProxyEnabled)
        settings.putBoolean("$proute_sniffing", cfg.routeSniffing)
        settings.putInt("$psniffing_timeout_ms", cfg.sniffingTimeoutMs)
        settings.putBoolean("$preprovision", cfg.reprovision)
        settings.putBoolean("$pinitialized", true)
    }

    private fun protocolDefaults(base: AetherConfig, protocol: AetherProtocol): AetherConfig {
        return when (protocol) {
            AetherProtocol.MASQUE -> base.copy(
                protocol = protocol,
                noise = AetherNoise.GFW,
                scanMode = AetherScanMode.TURBO,
                ipMode = AetherIpMode.AUTO,
                echEnabled = false,
                httpProxyEnabled = false,
                h2Mode = true,
                h2Fragment = false,
                fragmentSize = "16-32",
                fragmentDelay = "2-10",
                noDataCheck = false,
                quickReconnect = true,
                peer = "",
                wgPeer = "",
                wiwOuter = "",
                wiwInner = "",
                wiwScan = true,
                masqueMtu = 0,
                netstackTcpRx = 0,
                netstackTcpTx = 0,
                keepaliveEnabled = true,
                keepalive = 5,
                validateSecs = 10,
                reconnectSecs = 2,
                wgEndpointCooldownSecs = 300,
                noProfileRetry = false,
                tlsGroups = "",
                mtu = 1320
            )
            AetherProtocol.WG -> base.copy(
                protocol = protocol,
                noise = AetherNoise.AGGRESSIVE,
                scanMode = AetherScanMode.STEALTH,
                ipMode = AetherIpMode.AUTO,
                echEnabled = false,
                httpProxyEnabled = true,
                h2Mode = true,
                h2Fragment = false,
                fragmentSize = "16-32",
                fragmentDelay = "2-10",
                noDataCheck = false,
                quickReconnect = true,
                peer = "",
                wgPeer = "",
                wiwOuter = "",
                wiwInner = "",
                wiwScan = true,
                masqueMtu = 0,
                netstackTcpRx = 0,
                netstackTcpTx = 0,
                keepaliveEnabled = true,
                keepalive = 5,
                validateSecs = 10,
                reconnectSecs = 2,
                wgEndpointCooldownSecs = 300,
                noProfileRetry = false,
                tlsGroups = "",
                mtu = 1330
            )
            AetherProtocol.GOOL -> base.copy(
                protocol = protocol,
                noise = AetherNoise.AGGRESSIVE,
                scanMode = AetherScanMode.STEALTH,
                ipMode = AetherIpMode.AUTO,
                echEnabled = false,
                httpProxyEnabled = true,
                h2Mode = true,
                h2Fragment = false,
                fragmentSize = "16-32",
                fragmentDelay = "2-10",
                noDataCheck = false,
                quickReconnect = true,
                peer = "",
                wgPeer = "",
                wiwOuter = "",
                wiwInner = "",
                wiwScan = true,
                masqueMtu = 0,
                netstackTcpRx = 0,
                netstackTcpTx = 0,
                keepaliveEnabled = true,
                keepalive = 5,
                validateSecs = 10,
                reconnectSecs = 2,
                wgEndpointCooldownSecs = 300,
                noProfileRetry = false,
                tlsGroups = "",
                mtu = 1330
            )
            AetherProtocol.ZERO_TRUST -> base.copy(
                protocol = protocol,
                noise = AetherNoise.OFF,
                scanMode = AetherScanMode.BALANCED,
                ipMode = AetherIpMode.AUTO,
                echEnabled = false,
                httpProxyEnabled = false,
                h2Mode = true,
                h2Fragment = false,
                fragmentSize = "16-32",
                fragmentDelay = "2-10",
                noDataCheck = false,
                quickReconnect = true,
                peer = "",
                wgPeer = "",
                wiwOuter = "",
                wiwInner = "",
                wiwScan = true,
                masqueMtu = 0,
                netstackTcpRx = 0,
                netstackTcpTx = 0,
                keepaliveEnabled = true,
                keepalive = 5,
                validateSecs = 10,
                reconnectSecs = 2,
                wgEndpointCooldownSecs = 300,
                noProfileRetry = false,
                tlsGroups = "",
                mtu = 1420
            )
        }
    }

    private fun loadProtocolSettings(protocol: AetherProtocol, base: AetherConfig): AetherConfig {
        val p = "protocol_${protocol.name}_"
        if (!settings.getBoolean("$pinitialized", false)) {
            return protocolDefaults(base, protocol)
        }
        return base.copy(
            protocol = protocol,
            noise = runCatching { AetherNoise.valueOf(settings.getString("$pnoise", "")) }.getOrDefault(base.noise),
            scanMode = runCatching { AetherScanMode.valueOf(settings.getString("$pscan_mode", "")) }.getOrDefault(base.scanMode),
            ipMode = runCatching { AetherIpMode.valueOf(settings.getString("$pip_mode", "")) }.getOrDefault(base.ipMode),
            echEnabled = settings.getBoolean("$pech_enabled", false),
            httpProxyEnabled = settings.getBoolean("$phttp_proxy_enabled", base.httpProxyEnabled),
            h2Mode = settings.getBoolean("$ph2_mode", true),
            h2Fragment = settings.getBoolean("$ph2_fragment", false),
            fragmentSize = settings.getString("$pfragment_size", "16-32"),
            fragmentDelay = settings.getString("$pfragment_delay", "2-10"),
            noDataCheck = settings.getBoolean("$pno_data_check", false),
            quickReconnect = settings.getBoolean("$pquick_reconnect", true),
            peer = settings.getString("$ppeer", ""),
            wgPeer = settings.getString("$pwg_peer", ""),
            wiwOuter = settings.getString("$pwiw_outer", ""),
            wiwInner = settings.getString("$pwiw_inner", ""),
            wiwScan = settings.getBoolean("$pwiw_scan", true),
            masqueMtu = settings.getInt("$pmasque_mtu", 0),
            netstackTcpRx = settings.getInt("$pnetstack_tcp_rx", 0),
            netstackTcpTx = settings.getInt("$pnetstack_tcp_tx", 0),
            keepaliveEnabled = settings.getBoolean("$pkeepalive_enabled", true),
            keepalive = settings.getInt("$pkeepalive", 5),
            validateSecs = settings.getInt("$pvalidate_secs", 10),
            reconnectSecs = settings.getInt("$preconnect_secs", 2),
            wgEndpointCooldownSecs = settings.getInt("$pwg_endpoint_cooldown_secs", 300),
            noProfileRetry = settings.getBoolean("$pno_profile_retry", false),
            tlsGroups = settings.getString("$ptls_groups", ""),
            mtu = settings.getInt("$pmtu", 1100),
            teamName = settings.getString("$pteam_name", ""),
            accessEmail = settings.getString("$paccess_email", ""),
            accessId = settings.getString("$paccess_id", ""),
            accessSecret = settings.getString("$paccess_secret", ""),
            accessToken = settings.getString("$paccess_token", ""),
            ztStaySignedIn = settings.getBoolean("$pzt_stay_signed_in", true),
            ztTokenExpiry = settings.getString("$pzt_token_expiry", "0").toLongOrNull() ?: 0,
            useGateway = settings.getBoolean("$puse_gateway", false),
            upstreamProxy = settings.getString("$pupstream_proxy", ""),
            upstreamProxyEnabled = settings.getBoolean("$pupstream_proxy_enabled", false),
            routeSniffing = settings.getBoolean("$proute_sniffing", true),
            sniffingTimeoutMs = settings.getInt("$psniffing_timeout_ms", 100),
            reprovision = settings.getBoolean("$preprovision", true)
        )
    }
}
