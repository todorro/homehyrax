package de.camperflower.homehyrax

import android.util.Base64
import de.camperflower.homehyrax.wgbridge.Wgbridge
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * ONVIF pan/tilt (RelativeMove) for a Tapo C210: port 2020, profile_1.
 * Uses the same local port forward as the video, so it follows the direct/tunnel route of the camera.
 */
object Ptz {
    private const val PORT = 2020
    private const val PATH = "/onvif/service"
    private const val PROFILE = "profile_1"
    private const val WSS = "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-"

    /** Blocking; call off the main thread. Throws if the camera does not accept the move. */
    fun move(app: WebApp, x: Float, y: Float) {
        val user = app.action?.user.orEmpty()
        val pass = app.action?.pass.orEmpty()
        val nonce = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val created = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())
        val sha = MessageDigest.getInstance("SHA-1")
        sha.update(nonce)
        sha.update(created.toByteArray())
        val digest = b64(sha.digest(pass.toByteArray()))
        val name = user.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val body = """<s:Envelope xmlns:s="http://www.w3.org/2003/05/soap-envelope"
 xmlns:tptz="http://www.onvif.org/ver20/ptz/wsdl" xmlns:tt="http://www.onvif.org/ver10/schema">
<s:Header><Security xmlns="${WSS}wssecurity-secext-1.0.xsd"><UsernameToken><Username>$name</Username>
<Password Type="${WSS}username-token-profile-1.0#PasswordDigest">$digest</Password>
<Nonce>${b64(nonce)}</Nonce>
<Created xmlns="${WSS}wssecurity-utility-1.0.xsd">$created</Created></UsernameToken></Security></s:Header>
<s:Body><tptz:RelativeMove><tptz:ProfileToken>$PROFILE</tptz:ProfileToken>
<tptz:Translation><tt:PanTilt x="$x" y="$y"/></tptz:Translation></tptz:RelativeMove></s:Body></s:Envelope>"""

        val host = app.host.let { if (':' in it) "[$it]" else it }
        val port = Wgbridge.forward("$host:$PORT")
        try {
            val c = URL("http://127.0.0.1:$port$PATH").openConnection() as HttpURLConnection
            try {
                c.connectTimeout = 5_000
                c.readTimeout = 8_000
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/soap+xml; charset=utf-8")
                c.setRequestProperty("Connection", "close")
                c.outputStream.use { it.write(body.toByteArray()) }
                val code = c.responseCode
                if (code != 200) error("HTTP $code")
            } finally {
                c.disconnect()
            }
        } finally {
            Wgbridge.stopForward(port)
        }
    }

    private fun b64(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
}
