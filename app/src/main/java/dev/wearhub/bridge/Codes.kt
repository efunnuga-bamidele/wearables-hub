package dev.wearhub.bridge

import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private val b64e = Base64.getUrlEncoder().withoutPadding()
private val b64d = Base64.getUrlDecoder()

/** Where the relay is. Pasted once, so no address is baked into the public source. */
data class Relay(val url: String, val key: String) {
    companion object {
        private const val PREFIX = "wearhub-relay:"
        private val HOST = Regex("https://[a-z0-9]{10,40}\\.supabase\\.co")

        fun parse(text: String): Relay? {
            val body = text.trim().takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX) ?: return null
            val parts = runCatching { String(b64d.decode(body), Charsets.UTF_8).split("|") }.getOrNull() ?: return null
            if (parts.size != 2 || !HOST.matches(parts[0]) || parts[1].length !in 20..400) return null
            if (parts[1].any { it.isWhitespace() || it.isISOControl() }) return null
            return Relay(parts[0], parts[1])
        }
    }
}

/**
 * One bridge session. [secret] is shown to the user as a session code to paste into the chat, and
 * never goes to the relay. Each direction has its own key, so a message can't be reflected back.
 */
class SessionKeys(val id: UUID, private val secret: ByteArray) {
    init { require(secret.size == 32) }

    val code: String get() = "wearhub-session:$id:${b64e.encodeToString(secret)}"

    /** Lets the relay recognise this phone. It reveals nothing about the message keys. */
    val token: String = b64e.encodeToString(derive("relay-token"))
    private val toPhone = derive("to-phone")
    private val fromPhone = derive("from-phone")

    private fun derive(label: String): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(secret, "HmacSHA256"))
        doFinal("wearhub-bridge-v1|$label|$id".toByteArray())
    }

    fun openFromClaude(body: String): String = open(toPhone, "to-phone", body)
    fun sealForClaude(text: String): String = seal(fromPhone, "from-phone", text)
    internal fun sealFromClaude(text: String): String = seal(toPhone, "to-phone", text)
    internal fun openFromPhone(body: String): String = open(fromPhone, "from-phone", body)

    private fun seal(key: ByteArray, label: String, text: String): String {
        val nonce = ByteArray(12).also { random.nextBytes(it) }
        return b64e.encodeToString(nonce + cipher(Cipher.ENCRYPT_MODE, key, nonce, label).doFinal(text.toByteArray()))
    }

    private fun open(key: ByteArray, label: String, body: String): String {
        val raw = b64d.decode(body.trim())
        require(raw.size > 28) { "message too short" }
        val c = cipher(Cipher.DECRYPT_MODE, key, raw.copyOf(12), label)
        return String(c.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
    }

    private fun cipher(mode: Int, key: ByteArray, nonce: ByteArray, label: String) =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            updateAAD("$id|$label".toByteArray())
        }

    companion object {
        private val random = SecureRandom()
        fun create() = SessionKeys(UUID.randomUUID(), ByteArray(32).also { random.nextBytes(it) })
    }
}
