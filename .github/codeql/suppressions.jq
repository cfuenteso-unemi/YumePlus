# Narrow, reviewed CodeQL suppressions (rule + exact path). Everything else is reported as-is.
# Each entry is justified in docs/security/AUDIT.md ("CodeQL suppressions").
#  1. Weak-crypto rules on interop code that must match third-party formats bit-for-bit:
#     - sources/js/JsCrypto.kt: CryptoJS AES-CBC + EVP_BytesToKey(MD5) used by websites.
#     - eu/kanade/**: vendored Tachiyomi/Aniyomi API; generateId() = MD5 must match upstream ids.
#     - youtube/YtAuthHash.kt: SAPISIDHASH is SHA-1 by YouTube's definition (request signing, not storage).
#     - scrobble/LastFmSignature.kt: Last.fm's api_sig is MD5 by Last.fm's definition (request signing).
#     - music/server/SubsonicToken.kt (r50, CQ-140): the Subsonic API token login is t = md5(password + salt) by the
#       protocol's definition (request signing with a fresh salt per request; the password is Keystore-sealed).
#     - com/lagradost/cloudstream3/extractors/{Vidplay,VidSrcTo}.kt: CloudStream v4.5.2 extractors (shipped
#       because extensions call them); the sites encode their stream ids with RC4, so decoding must use RC4.
#  2. Certificate pinning on hosts Yumeiro does not control (Kitsu/Trakt APIs rotate certs;
#     Plex is user-hosted; the UnifiedPush server in notify/PushWake.kt is whatever the user's
#     push app uses, e.g. ntfy.sh or self-hosted; youtube/YtAccount.kt checks a pasted cookie with
#     youtube.com, whose certificates Google rotates; online/subtitles/{OpenSubtitles,SubDL,SubSource}.kt
#     call third-party subtitle APIs behind CDNs that rotate certificates, HTTPS-only in
#     network_security_config.xml, and the user's key never follows a redirect off the site
#     (SubtitleNet.keyScoped); tracking/Simkl.kt, scrobble/LastFm.kt and lyrics/LrcLib.kt call
#     third-party APIs (Simkl, Last.fm, LRCLIB) that rotate certificates, HTTPS-only as above;
#     notify/CloudAlerts.kt calls our own Worker on Cloudflare, whose edge certificates Cloudflare
#     issues and rotates automatically (only an endpoint + AniList ids are sent), HTTPS-only.
#     A stale pin would silently break them, so system CAs only.
#  3. JavaScript in the Google sign-in WebView (ui/screens/settings/YouTubeAccountScreen.kt): Google's own
#     sign-in page does not work without it. Only accounts.google.com / youtube.com are loaded, file and
#     content access are off, non-http schemes are blocked (SafeWebView.harden).
#     Same rule in the captcha / site sign-in page (ui/screens/online/BrowserCheckHost.kt): Cloudflare,
#     Turnstile, hCaptcha and site logins are JavaScript. No JS bridge, file and content access off,
#     navigations / pop-ups / sub-requests filtered by AdShield, the pop-up probe runs without JavaScript.
#  4. The stream finder page (ui/screens/stream/PageStreamFinderDialog.kt) opens a site's own video player,
#     which is JavaScript. Its bridge "MTFinder" exposes only two @JavascriptInterface methods that take a
#     string (a media URL to record, a DRM system name filtered to 40 safe chars); no other Java is reachable
#     (minSdk > 17). File and content access off, non-http schemes blocked, ads filtered (SafeWebView, AdFilter).
#     Same for the off-screen stream capture (online/web/HeadlessCapture.kt, same "MTFinder" bridge shape) and the
#     background site check (online/web/BrowserCheck.kt, no bridge): both load a site's own JavaScript page.
#  5. More third-party hosts for rule 2 (same reasoning, HTTPS-only, system CAs): AniList / AniSkip / ARM id
#     mapping (online/anime/{AniList,AniSkip,AnimeIds}.kt), YouTube Music (youtube/music/YtMusicApi.kt), Firebase
#     Cloud Messaging via Google (notify/FcmPush.kt), the extension market repo lists on GitHub / user repos
#     (online/ExtensionMarket.kt), user-pasted links (sources/UniversalAdd.kt) and subtitle search
#     (subtitles/OnlineSubtitles.kt).
#  6. websettings-allow-content-access on WebViews whose settings are set false where they are created
#     (page.settings.allowFileAccess/allowContentAccess = false, plus SafeWebView.harden). The query treats
#     later reads of a WebView held in a variable / Compose state as new, unconfigured WebViews.
#  8. (2026-11-23, CQ-87..108) ScriptCrypto.kt is the host half of the crypto-js shim for Nuvio scrapers (rule 1:
#     MD5 / HmacMD5 / TripleDES-CBC because the sites use them; decodes third-party data, protects nothing of ours).
#     Pinning (rule 2): EpisodeStills.kt (TVmaze, ani.zip), online/upcoming/Upcoming.kt (Simkl calendar CDN),
#     stream/TeraBoxApi.kt (TeraBox share hosts); torrent/TorrentEngine.kt and telegram/td/TdEngine.kt download a
#     native library from GitHub and only load it if its SHA-256 matches the pin compiled into the app (content
#     pinning, stronger than a certificate pin). stream/CloudRecapture.kt: the off-screen stream re-capture, same
#     JavaScript page + string-only "MTFinder" bridge as HeadlessCapture (rule 4).
#  9. (2026-11-27, CQ-111..118) Pinning (rule 2): tracking/v2/TrackReading.kt (MyAnimeList / AniList / Kitsu reading
#     progress, HTTPS-only for the token hosts in network_security_config.xml), online/meta/TitleFacts.kt (Cinemeta,
#     Simkl, Wikidata public metadata), online/anime/IntroDb.kt (IntroDB skip segments, no account data).
#     Content access (rule 6): online/ExtensionCheckWindows.kt only finds an extension's own check WebView; it turns
#     content and file access off on it when found (harden) and only reads the page (read-only JavaScript).
# 10. (2026-11-27, CQ-119..120) Pinning (rule 2): network/AppProxy.kt open() only adds the user's proxy to a
#     HttpURLConnection; the hosts are its callers': GitHub Releases (update/GitHubReleaseClient.kt; the APK must match
#     its SHA-256 and the installed app's signing certificate before install, update/ApkInstaller.kt), subtitle search (already rule 5)
#     and BlackSource (online/blacksource/BlackSource.kt: public genre search on the Yumeiro Cloud host, behind
#     Cloudflare whose certificates rotate, no account data). HTTPS-only, system CAs.
# 11. (2026-12-04, CQ-121..126) Pinning (rule 2): online/subtitles/FreeSubtitles.kt (OpenSubtitles v3 index on
#     strem.io, SubtitleCat; public subtitle search, no account data) and sports/SportsScores.kt (ESPN, TheSportsDB
#     public scores); HTTPS-only in network_security_config.xml (TokenHostsHttpsOnlyTest), system CAs.
#     JavaScript + content access (rules 4 and 6): sources/ecosystem/HikariHost.kt rendered() runs a site's own
#     page off screen so a Hikari extension can read the DOM after its scripts. No JS bridge, SafeWebView.harden,
#     allowFileAccess/allowContentAccess = false where it is created, only http(s) URLs load or navigate
#     (isWebUrl, HikariHostTest), and the WebView is destroyed after one read.
# 12. (2026-12-07, r39) Pinning (rule 2): tracking/mal/MalTrack.kt (MyAnimeList API v2 list updates and title search;
#     myanimelist.net is HTTPS-only in network_security_config.xml, the token never leaves api.myanimelist.net) and
#     addons/BlocklistDiscovery.kt (GitHub contents API listing public ad-block lists, no account data; github.com is
#     HTTPS-only). Content access (rule 6): online/web/AdGate.kt sink() and online/reddit/RedditBrowserFeed.kt set
#     allowFileAccess/allowContentAccess = false where the WebView is created. JavaScript (rule 3/4 shape):
#     RedditBrowserFeed.kt loads only https://www.reddit.com/robots.txt off screen so the feed request carries
#     Reddit's own browser check; no JS bridge, SafeWebView.harden, destroyed after one read.
# 13. (2026-12-12, r50, CQ-138..139) Pinning (rule 2): watch/WatchTogether.kt opens internet watch rooms on our own
#     Worker (BuildConfig.CLOUD_HOST, https/wss only) on Cloudflare, the same host as notify/CloudAlerts.kt; Cloudflare
#     issues and rotates its edge certificates automatically, so a pin would break rooms at each rotation. Only a room
#     code, a display name and play/pause/seek/episode messages are sent; nothing is stored after the room empties.
# 14. (2026-12-17, r54, CQ-143) js/weak-cryptographic-algorithm in server/test/lastfm.test.ts: the test checks the
#     Worker's own MD5 against Node's MD5 (Last.fm's api_sig is MD5 by Last.fm's definition, rule 1); test code only.
# 15. (2026-12-17, r54, CQ-147..149) java/potentially-weak-cryptographic-algorithm in cloud/XChaCha.kt: the query flags
#     every algorithm name outside its short allow list; ChaCha20-Poly1305 (RFC 8439) is a modern AEAD, used here as
#     XChaCha20-Poly1305 for the Telegram Cloud file encryption (CloudCrypt). Not weak.
# 16. (2026-12-17, r55, CQ-151) Pinning (rule 2): youtube/YtAccountHttp.kt sends the user's own YouTube library
#     requests (youtubei on youtube.com / music.youtube.com) with the account; same hosts and reasoning as
#     youtube/YtAccount.kt: Google rotates its certificates, youtube.com is HTTPS-only, system CAs.
# 17. (2026-12-17, r57 sec4, CQ-152) JavaScript (rule 3 shape): online/web/CaptchaTokens.kt offScreen() renders a
#     Cloudflare Turnstile widget for a SkyStream plugin's solveCaptcha; Turnstile is JavaScript. The page is Yumeiro's
#     own HTML (site key filtered to [0-9A-Za-z_-]), only http(s) origins, no JS bridge (the token is read by
#     evaluateJavascript polling), SafeWebView.harden, allowFileAccess/allowContentAccess = false where it is created,
#     main-frame navigation blocked, destroyed after the check.
#  7. java/unsafe-cert-trust in network/DnsMessage.kt (DNS-over-TLS): the socket comes from the system
#     SSLSocketFactory (system CAs, no custom TrustManager), sets endpointIdentificationAlgorithm = "HTTPS" via
#     setSSLParameters before the handshake and then checks the name with the system HostnameVerifier. The
#     query's barrier doesn't follow Kotlin property setters through to the later socket reads.
def suppressed:
  (.ruleId // .rule.id) as $r
  | (.locations[0].physicalLocation.artifactLocation.uri // "") as $u
  | ((($r == "java/weak-cryptographic-algorithm") or ($r == "java/potentially-weak-cryptographic-algorithm"))
      and ($u | test("^app/src/main/java/(eu/kanade/|dev/asfakul/yumeiro/sources/js/JsCrypto\\.kt$|dev/asfakul/yumeiro/sources/ecosystem/ScriptCrypto\\.kt$|dev/asfakul/yumeiro/youtube/YtAuthHash\\.kt$|dev/asfakul/yumeiro/scrobble/LastFmSignature\\.kt$|dev/asfakul/yumeiro/music/server/SubsonicToken\\.kt$|com/lagradost/cloudstream3/extractors/(Vidplay|VidSrcTo)\\.kt$)")))
    or (($r == "java/android/missing-certificate-pinning")
      and ($u | test("^app/src/main/java/dev/asfakul/yumeiro/(tracking/(Kitsu|Trakt|Simkl)|scrobble/LastFm|lyrics/LrcLib|sources/servers/PlexProvider|notify/(PushWake|CloudAlerts)|watch/WatchTogether|youtube/YtAccount(Http)?|online/subtitles/(OpenSubtitles|SubDL|SubSource)|online/anime/(AniList|AniSkip|AnimeIds)|youtube/music/YtMusicApi|notify/FcmPush|online/ExtensionMarket|sources/UniversalAdd|subtitles/OnlineSubtitles|online/EpisodeStills|online/upcoming/Upcoming|stream/TeraBoxApi|stream/torrent/TorrentEngine|online/telegram/td/TdEngine|tracking/v2/TrackReading|online/meta/TitleFacts|online/anime/IntroDb|network/AppProxy|online/subtitles/FreeSubtitles|sports/SportsScores|tracking/mal/MalTrack|addons/BlocklistDiscovery)\\.kt$")))
    or (($r == "java/android/websettings-javascript-enabled")
      and (($u == "app/src/main/java/dev/asfakul/yumeiro/ui/screens/settings/YouTubeAccountScreen.kt")
        or ($u == "app/src/main/java/dev/asfakul/yumeiro/ui/screens/online/BrowserCheckHost.kt")
        or ($u == "app/src/main/java/dev/asfakul/yumeiro/ui/screens/stream/PageStreamFinderDialog.kt")
        or ($u == "app/src/main/java/dev/asfakul/yumeiro/online/web/HeadlessCapture.kt")
        or ($u == "app/src/main/java/dev/asfakul/yumeiro/online/web/BrowserCheck.kt")
        or ($u == "app/src/main/java/dev/asfakul/yumeiro/stream/CloudRecapture.kt")
        or ($u == "app/src/main/java/dev/asfakul/yumeiro/sources/ecosystem/HikariHost.kt")
        or ($u == "app/src/main/java/dev/asfakul/yumeiro/online/reddit/RedditBrowserFeed.kt")
        or ($u == "app/src/main/java/dev/asfakul/yumeiro/online/web/CaptchaTokens.kt")))
    or (($r == "java/android/webview-addjavascriptinterface")
      and (($u == "app/src/main/java/dev/asfakul/yumeiro/ui/screens/stream/PageStreamFinderDialog.kt")
        or ($u == "app/src/main/java/dev/asfakul/yumeiro/online/web/HeadlessCapture.kt")
        or ($u == "app/src/main/java/dev/asfakul/yumeiro/stream/CloudRecapture.kt")))
    or (($r == "java/android/websettings-allow-content-access")
      and ($u | test("^app/src/main/java/dev/asfakul/yumeiro/(ui/screens/stream/PageStreamFinderDialog|ui/screens/settings/YouTubeAccountScreen|online/web/HeadlessCapture|online/ExtensionCheckWindows|sources/ecosystem/HikariHost|online/web/AdGate|online/reddit/RedditBrowserFeed)\\.kt$")))
    or ((($r == "java/weak-cryptographic-algorithm") or ($r == "java/potentially-weak-cryptographic-algorithm"))
      and ($u == "app/src/main/java/dev/asfakul/yumeiro/online/download/HlsDownloader.kt"))
    or (($r == "java/potentially-weak-cryptographic-algorithm")
      and ($u == "app/src/main/java/dev/asfakul/yumeiro/cloud/XChaCha.kt"))
    or (($r == "js/weak-cryptographic-algorithm")
      and ($u == "server/test/lastfm.test.ts"))
    or (($r == "java/unsafe-cert-trust")
      and ($u == "app/src/main/java/dev/asfakul/yumeiro/network/DnsMessage.kt"));
.runs |= map(.results |= map(select(suppressed | not)))
