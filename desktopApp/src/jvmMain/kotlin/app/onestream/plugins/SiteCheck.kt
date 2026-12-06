package app.onestream.plugins

import app.onestream.Store
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Sites behind Cloudflare's browser check refuse plain requests. The app does not try to beat the check: it notices the
 * refusal ([blocked]) and, once the user has passed the check in their own browser and pasted the cookie, sends it along.
 */
class SiteCheck(private val store: Store) : Interceptor {
    private val _blocked = MutableStateFlow<Set<String>>(emptySet())
    val blocked: StateFlow<Set<String>> = _blocked

    override fun intercept(chain: Interceptor.Chain): Response {
        val host = chain.request().url.host
        val saved = store.data.value.siteChecks[host]
        val req = if (saved == null) chain.request() else chain.request().newBuilder()
            .header("Cookie", saved.cookie).apply { if (saved.userAgent.isNotBlank()) header("User-Agent", saved.userAgent) }.build()
        val res = chain.proceed(req)
        if (isChallenge(res.code, res.header("cf-mitigated"), res.header("Server"))) _blocked.update { it + host }
        else if (res.isSuccessful) _blocked.update { it - host }
        return res
    }

    companion object {
        fun isChallenge(code: Int, mitigated: String?, server: String?) =
            mitigated.equals("challenge", true) || (code in setOf(403, 503) && server?.startsWith("cloudflare", true) == true)

        /** `cf_clearance=abc` or just `abc` becomes a cookie header; null when it holds anything that could break the header. */
        fun cookieHeader(raw: String): String? {
            val t = raw.trim()
            if (t.isEmpty() || t.any { it < ' ' || it == '\u007f' }) return null
            return if ('=' in t) t else "cf_clearance=$t"
        }
    }
}
