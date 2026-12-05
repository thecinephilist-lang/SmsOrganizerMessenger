package app.smsorganizer.domain

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** The parts of the app a PIN can lock. Individual lists and people carry their own lock flag too. */
enum class Section(val label: String) {
    APP("Whole app"), PEOPLE("People"), SORTING("Lists & rules"), AI("AI manager"),
    SETTINGS("Settings"), JUNK_LOG("Junk log"), PENDING("Pending")
}

/** PIN hashing (PBKDF2-HMAC-SHA256, per-PIN random salt) and brute-force throttling. Pure JVM, unit-tested. */
object Pin {
    private const val ITERATIONS = 150_000
    private val b64 = Base64.getEncoder().withoutPadding()
    private val unb64 = Base64.getDecoder()

    fun isValidFormat(pin: String) = pin.length in 4..8 && pin.all { it.isDigit() }

    private fun derive(pin: String, salt: ByteArray, iterations: Int): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, iterations, 256)).encoded

    fun create(pin: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return "v1:$ITERATIONS:${b64.encodeToString(salt)}:${b64.encodeToString(derive(pin, salt, ITERATIONS))}"
    }

    fun verify(pin: String, record: String): Boolean = runCatching {
        val p = record.split(':')
        require(p.size == 4 && p[0] == "v1")
        MessageDigest.isEqual(unb64.decode(p[3]), derive(pin, unb64.decode(p[2]), p[1].toInt()))
    }.getOrDefault(false)

    /** 0 for the first 4 failures, then 30 s doubling up to 30 min. Persisted, so restarting the app doesn't reset it. */
    fun lockoutMillis(failures: Int): Long =
        if (failures < 5) 0 else minOf(30 * 60_000L, 30_000L shl minOf(failures - 5, 6))
}
