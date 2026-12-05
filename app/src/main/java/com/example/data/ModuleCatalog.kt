package com.example.data

enum class ModuleCategory(val label: String) {
    ALL("All"),
    CORE("Core"),
    MEDIA("Media"),
    SMART_HOME("Smart Home"),
    NETWORK("Network"),
    SYNC_SECURITY("Sync & Security")
}

enum class CpuProfile(val label: String) {
    LOW("Low CPU"),
    MEDIUM("Medium CPU"),
    HIGH("High CPU")
}

enum class RamFitLevel(val label: String) {
    COMFORTABLE("Fits easily"),
    MODERATE("Moderate load"),
    HEAVY("Tight RAM"),
    REQUIRES_64BIT("Needs 64-bit")
}

data class ServerModule(
    val id: String,
    val name: String,
    val summary: String,
    val category: ModuleCategory,
    val defaultPort: String,
    val memoryRangeLabel: String,
    val typicalRamMb: Int,
    val cpuProfile: CpuProfile,
    val heavyUsageNote: String,
    val updateDriver: String,
    val requires64Bit: Boolean = false,
    val isBuiltIn: Boolean = false,
    val setupCommand: String,
    val aiPrompt: String
)

object ModuleCatalog {

    val all: List<ServerModule> = listOf(
        ServerModule(
            id = "dashboard",
            name = "Web Dashboard",
            summary = "Live embedded LAN web console, telemetry JSON API, and module index.",
            category = ModuleCategory.CORE,
            defaultPort = "8800",
            memoryRangeLabel = "~75 MB",
            typicalRamMb = 75,
            cpuProfile = CpuProfile.LOW,
            heavyUsageNote = "Light HTTP polling every 5 seconds for live vitals and modules.",
            updateDriver = "built-in",
            isBuiltIn = true,
            setupCommand = "curl -s http://<phone-ip>:8800/api/overview",
            aiPrompt = "How can I safely access my Venu Server web dashboard on port 8800 from other devices on my LAN or remotely?"
        ),
        ServerModule(
            id = "ftp",
            name = "FTP File Server",
            summary = "Built-in RFC 959 FTP server (PASV/EPSV/MLSD) for LAN file transfers with FileZilla, WinSCP & Explorer.",
            category = ModuleCategory.CORE,
            defaultPort = "2121",
            memoryRangeLabel = "~15 MB",
            typicalRamMb = 15,
            cpuProfile = CpuProfile.LOW,
            heavyUsageNote = "Streams files in 32 KB buffers; supports resume (REST), read-only & auth controls.",
            updateDriver = "built-in",
            isBuiltIn = true,
            setupCommand = "ftp ftp://venu@<phone-ip>:2121",
            aiPrompt = "How do I connect FileZilla or Windows Explorer to my Venu Server FTP server on port 2121?"
        ),
        ServerModule(
            id = "adguard",
            name = "AdGuard Home",
            summary = "Network-wide DNS filtering, ad blocking, blocklists, and query logs.",
            category = ModuleCategory.NETWORK,
            defaultPort = "3000 / DNS 1053",
            memoryRangeLabel = "40–100 MB",
            typicalRamMb = 80,
            cpuProfile = CpuProfile.LOW,
            heavyUsageNote = "Bigger DNS blocklists increase resident memory footprint.",
            updateDriver = "stamp",
            setupCommand = "dig @<phone-ip> -p 1053 example.com",
            aiPrompt = "Explain how to configure AdGuard Home on port 1053 on unrooted Android with Tailscale forwarding DNS port 53."
        ),
        ServerModule(
            id = "aria2",
            name = "aria2 RPC",
            summary = "Ultra-lightweight torrent & download daemon driven by Radarr/Sonarr.",
            category = ModuleCategory.MEDIA,
            defaultPort = "6800",
            memoryRangeLabel = "10–30 MB",
            typicalRamMb = 25,
            cpuProfile = CpuProfile.LOW,
            heavyUsageNote = "Grows with active torrents; binds RPC to loopback only.",
            updateDriver = "apk",
            setupCommand = "apk add --no-cache aria2",
            aiPrompt = "Give me a hardened loopback-only aria2.conf example for an Android home server."
        ),
        ServerModule(
            id = "caddy",
            name = "Caddy Web Hosting",
            summary = "Modern HTTP/HTTPS reverse proxy and static/app site server for ~/www.",
            category = ModuleCategory.CORE,
            defaultPort = "8080",
            memoryRangeLabel = "40–60 MB",
            typicalRamMb = 50,
            cpuProfile = CpuProfile.LOW,
            heavyUsageNote = "Uses 127.0.0.1:2019 admin API; scales smoothly with site traffic.",
            updateDriver = "stamp",
            setupCommand = "caddy run --config ~/Caddyfile --adapter caddyfile",
            aiPrompt = "Write a clean Caddyfile using numeric loopback admin 127.0.0.1:2019 to serve ~/www and reverse-proxy port 8800."
        ),
        ServerModule(
            id = "cloudflared",
            name = "Cloudflare Tunnel",
            summary = "Encrypted public HTTPS remote access behind CGNAT without port forwarding.",
            category = ModuleCategory.NETWORK,
            defaultPort = "Outbound TLS",
            memoryRangeLabel = "30–60 MB",
            typicalRamMb = 45,
            cpuProfile = CpuProfile.LOW,
            heavyUsageNote = "Scales proportionally with tunneled HTTP/WebSocket traffic.",
            updateDriver = "stamp",
            setupCommand = "cloudflared tunnel --url http://127.0.0.1:8800",
            aiPrompt = "Walk me through exposing a self-hosted service on my Android server via Cloudflare Tunnel behind CGNAT."
        ),
        ServerModule(
            id = "flaresolverr",
            name = "Cloudflare Solver",
            summary = "WebView-backed FlareSolverr-compatible proxy for Prowlarr indexers.",
            category = ModuleCategory.MEDIA,
            defaultPort = "8191",
            memoryRangeLabel = "20–40 MB idle",
            typicalRamMb = 120,
            cpuProfile = CpuProfile.MEDIUM,
            heavyUsageNote = "Spikes to 100–250 MB while actively resolving a browser challenge.",
            updateDriver = "manual",
            setupCommand = "# Tag Prowlarr indexers with 'flaresolverr' (loopback only)",
            aiPrompt = "How does tagging Prowlarr indexers with flaresolverr work on a loopback-only Android server?"
        ),
        ServerModule(
            id = "homeassistant",
            name = "Home Assistant",
            summary = "Local smart-home hub supporting network and cloud integrations.",
            category = ModuleCategory.SMART_HOME,
            defaultPort = "8123",
            memoryRangeLabel = "300–500 MB",
            typicalRamMb = 420,
            cpuProfile = CpuProfile.MEDIUM,
            heavyUsageNote = "Depends on enabled integrations; no raw USB Zigbee/Z-Wave in sandbox.",
            updateDriver = "pypi",
            setupCommand = "UV_LINK_MODE=copy uv pip install homeassistant",
            aiPrompt = "What smart-home integrations work best on Home Assistant running on an unrooted Android phone?"
        ),
        ServerModule(
            id = "immich",
            name = "Immich Photos",
            summary = "Self-hosted photo and video backup library (ML disabled on phone).",
            category = ModuleCategory.MEDIA,
            defaultPort = "2283",
            memoryRangeLabel = "0.8–1.5 GB",
            typicalRamMb = 1200,
            cpuProfile = CpuProfile.HIGH,
            heavyUsageNote = "Thumbnail & video transcoding after bulk uploads use every CPU core.",
            updateDriver = "oci",
            requires64Bit = true,
            setupCommand = "# Requires 64-bit ARM64 & 6 GB+ RAM recommended",
            aiPrompt = "Can my current phone run Immich smoothly based on my live RAM and storage? What settings should I tune?"
        ),
        ServerModule(
            id = "jellyfin",
            name = "Jellyfin Media",
            summary = "Personal movie, TV & music streaming server with MediaCodec encode shim.",
            category = ModuleCategory.MEDIA,
            defaultPort = "8096",
            memoryRangeLabel = "200–450 MB",
            typicalRamMb = 340,
            cpuProfile = CpuProfile.HIGH,
            heavyUsageNote = "Light on Direct Play; software decode/HDR tone mapping uses all cores.",
            updateDriver = "stamp",
            setupCommand = "# Share Media/ folder with qBittorrent for auto library scans",
            aiPrompt = "How do I optimize Jellyfin for Direct Play on an Android phone server to minimize heat and CPU load?"
        ),
        ServerModule(
            id = "seerr",
            name = "Jellyseerr (Seerr)",
            summary = "Search and request portal that feeds movies and shows to Radarr/Sonarr.",
            category = ModuleCategory.MEDIA,
            defaultPort = "5055",
            memoryRangeLabel = "190–300 MB",
            typicalRamMb = 240,
            cpuProfile = CpuProfile.LOW,
            heavyUsageNote = "Mostly idle; wakes briefly while browsing metadata.",
            updateDriver = "oci",
            setupCommand = "# Connects automatically to Jellyfin, Radarr & Sonarr",
            aiPrompt = "How do Jellyseerr, Prowlarr, Radarr, and Sonarr connect together in an *arr media stack?"
        ),
        ServerModule(
            id = "mosquitto",
            name = "Eclipse Mosquitto",
            summary = "Password-protected MQTT message broker for smart-home IoT devices.",
            category = ModuleCategory.SMART_HOME,
            defaultPort = "18830",
            memoryRangeLabel = "5–15 MB",
            typicalRamMb = 12,
            cpuProfile = CpuProfile.LOW,
            heavyUsageNote = "Keeps retained messages across restarts; tiny memory footprint.",
            updateDriver = "apk",
            setupCommand = "mosquitto_sub -h <phone-ip> -p 18830 -u venu -P <pass> -t '#'",
            aiPrompt = "Show me how to connect Home Assistant and an ESP32 sensor to Eclipse Mosquitto on port 18830."
        ),
        ServerModule(
            id = "prowlarr",
            name = "Prowlarr",
            summary = "Central indexer manager syncing configurations to Radarr and Sonarr.",
            category = ModuleCategory.MEDIA,
            defaultPort = "9696",
            memoryRangeLabel = "150–200 MB",
            typicalRamMb = 175,
            cpuProfile = CpuProfile.LOW,
            heavyUsageNote = "Short CPU bursts during indexer queries.",
            updateDriver = "stamp",
            setupCommand = "# Set login credentials immediately on first localhost visit",
            aiPrompt = "Best practices for securing Prowlarr, Radarr, and Sonarr on a local home network?"
        ),
        ServerModule(
            id = "qbittorrent",
            name = "qBittorrent",
            summary = "Web-UI torrent client downloading into Jellyfin's shared Media folder.",
            category = ModuleCategory.MEDIA,
            defaultPort = "8081",
            memoryRangeLabel = "40–150 MB",
            typicalRamMb = 95,
            cpuProfile = CpuProfile.MEDIUM,
            heavyUsageNote = "Hash-checking completed downloads peaks CPU briefly.",
            updateDriver = "apk",
            setupCommand = "apk add --no-cache qbittorrent-nox",
            aiPrompt = "Compare qBittorrent vs aria2 for running on an older Android phone with limited RAM and battery care."
        ),
        ServerModule(
            id = "radarr",
            name = "Radarr",
            summary = "Automated movie tracker, renamer, and library organizer.",
            category = ModuleCategory.MEDIA,
            defaultPort = "7878",
            memoryRangeLabel = "180–300 MB",
            typicalRamMb = 240,
            cpuProfile = CpuProfile.LOW,
            heavyUsageNote = "Busier during media import moves and full library rescans.",
            updateDriver = "stamp",
            setupCommand = "# Maps Media/Movies beside shared download directory",
            aiPrompt = "Why should Radarr avoid FAT32 removable storage for large movie files on Android?"
        ),
        ServerModule(
            id = "sonarr",
            name = "Sonarr v5",
            summary = "Automated TV series collection manager (v5 compatible with Android).",
            category = ModuleCategory.MEDIA,
            defaultPort = "8989",
            memoryRangeLabel = "200–300 MB",
            typicalRamMb = 250,
            cpuProfile = CpuProfile.LOW,
            heavyUsageNote = "Busier when importing season packs or scanning large libraries.",
            updateDriver = "stamp",
            setupCommand = "# Uses Sonarr v5 runtime; set folder rename instead of hard links",
            aiPrompt = "Explain why hard links behave differently under unrooted Android proot when configuring Sonarr."
        ),
        ServerModule(
            id = "ssh",
            name = "SSH & SFTP",
            summary = "Public-key encrypted remote shell, port forwarding, and SFTP file access.",
            category = ModuleCategory.CORE,
            defaultPort = "8022",
            memoryRangeLabel = "~10 MB",
            typicalRamMb = 10,
            cpuProfile = CpuProfile.LOW,
            heavyUsageNote = "Slight CPU uptick during high-throughput SFTP folder transfers.",
            updateDriver = "stamp",
            setupCommand = "ssh -p 8022 venu@<phone-ip>",
            aiPrompt = "How do I generate an ed25519 SSH key and configure ~/.ssh/config for my Venu Server on port 8022?"
        ),
        ServerModule(
            id = "stalwart",
            name = "Stalwart Mail",
            summary = "Self-hosted SMTP, IMAP, and JMAP mail server with DNS health checks.",
            category = ModuleCategory.SYNC_SECURITY,
            defaultPort = "2525 / 9930 / 8825",
            memoryRangeLabel = "80–200 MB",
            typicalRamMb = 150,
            cpuProfile = CpuProfile.LOW,
            heavyUsageNote = "Needs an SMTP relay when home ISP blocks port 25 or uses CGNAT.",
            updateDriver = "stamp",
            setupCommand = "# Configure MX, SPF, DKIM & DMARC records with relay option",
            aiPrompt = "Explain the SPF, DKIM, and DMARC DNS records needed to run Stalwart Mail through a relay."
        ),
        ServerModule(
            id = "syncthing",
            name = "Syncthing",
            summary = "Encrypted peer-to-peer folder sync across phones & PCs with no cloud.",
            category = ModuleCategory.SYNC_SECURITY,
            defaultPort = "8384 / 22000",
            memoryRangeLabel = "40–150 MB",
            typicalRamMb = 90,
            cpuProfile = CpuProfile.MEDIUM,
            heavyUsageNote = "Initial scan and SHA hashing of large folders keeps a core active.",
            updateDriver = "apk",
            setupCommand = "apk add --no-cache syncthing",
            aiPrompt = "Give me tips for configuring Syncthing ignore-permissions on an exFAT SD card / USB OTG drive."
        ),
        ServerModule(
            id = "tailscale",
            name = "Tailscale Mesh VPN",
            summary = "Private WireGuard tailnet connecting all your devices securely behind NAT.",
            category = ModuleCategory.NETWORK,
            defaultPort = "WireGuard",
            memoryRangeLabel = "40–80 MB",
            typicalRamMb = 60,
            cpuProfile = CpuProfile.MEDIUM,
            heavyUsageNote = "Encrypts traffic in software; large file transfers keep one core busy.",
            updateDriver = "stamp",
            setupCommand = "tailscale status && tailscale ip -4",
            aiPrompt = "How does Tailscale work cleanly with a home server phone behind CGNAT compared to Cloudflare Tunnel?"
        ),
        ServerModule(
            id = "vaultwarden",
            name = "Vaultwarden",
            summary = "Self-hosted Bitwarden-compatible password manager (loopback + HTTPS).",
            category = ModuleCategory.SYNC_SECURITY,
            defaultPort = "8000",
            memoryRangeLabel = "30–90 MB",
            typicalRamMb = 45,
            cpuProfile = CpuProfile.LOW,
            heavyUsageNote = "~32 MB idle; rises briefly during Argon2 login hashing or vault sync.",
            updateDriver = "stamp",
            setupCommand = "# Reverse-proxy over HTTPS via Caddy or Tailscale Serve",
            aiPrompt = "Why does Vaultwarden require HTTPS for Bitwarden clients and how should I set it up securely?"
        )
    ).sortedWith(compareByDescending<ServerModule> { it.isBuiltIn }.thenBy { it.name.lowercase() })

    fun evaluateRamFit(module: ServerModule, vitals: DeviceVitals): RamFitLevel {
        if (module.requires64Bit && !vitals.is64Bit) {
            return RamFitLevel.REQUIRES_64BIT
        }
        val avail = vitals.availableRamMb
        val total = vitals.totalRamMb
        if (total <= 0L) return RamFitLevel.COMFORTABLE
        return when {
            module.typicalRamMb <= avail * 0.25f -> RamFitLevel.COMFORTABLE
            module.typicalRamMb <= avail * 0.55f -> RamFitLevel.MODERATE
            else -> RamFitLevel.HEAVY
        }
    }
}
