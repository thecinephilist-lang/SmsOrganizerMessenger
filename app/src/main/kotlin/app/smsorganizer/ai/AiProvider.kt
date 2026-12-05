package app.smsorganizer.ai

import android.content.Context
import app.smsorganizer.BuildConfig
import app.smsorganizer.data.AppSettings
import app.smsorganizer.data.Secrets
import app.smsorganizer.domain.AiEndpoints
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class AiHttpException(val code: Int, message: String) : Exception("HTTP $code: $message")

/**
 * A model the AI manager can ask. It only ever receives text and returns text; the app validates the reply
 * (domain.AiProtocol) so a provider can't do anything except pick one of your lists.
 */
interface AiProvider {
    val label: String
    /** True when the request leaves this device. Remote providers only ever see redacted text. */
    val isRemote: Boolean
    suspend fun complete(system: String, user: String): String
}

/**
 * Runs a .litertlm model fully on-device with Google's LiteRT-LM (the same engine the Google AI Edge Gallery app is built on).
 * Edge Gallery itself is a showcase app with no documented cross-app API, so we embed the engine and load a model file you
 * import (e.g. a Gemma .litertlm from the LiteRT Community on Hugging Face). Nothing leaves the phone.
 */
class LiteRtLmProvider(private val ctx: Context, private val modelPath: String) : AiProvider {
    override val label = "On-device model (LiteRT-LM)"
    override val isRemote = false

    override suspend fun complete(system: String, user: String): String = withContext(Dispatchers.Default) {
        holderLock.withLock {
            val e = engineFor(modelPath)
            e.createConversation(ConversationConfig(
                systemInstruction = Contents.of(system),
                samplerConfig = SamplerConfig(topK = 10, topP = 0.95, temperature = 0.1),
            )).use { it.sendMessage(user).toString() }
        }
    }

    private fun engineFor(path: String): Engine {
        if (engine != null && enginePath == path) return engine!!
        engine?.close()
        // Loading can take several seconds; this only runs inside the background AI review.
        return Engine(EngineConfig(modelPath = path, backend = Backend.CPU(), cacheDir = ctx.cacheDir.path)).also { it.initialize(); engine = it; enginePath = path }
    }

    companion object {
        private val holderLock = Mutex()
        private var engine: Engine? = null
        private var enginePath: String? = null
        fun modelFile(ctx: Context) = File(ctx.filesDir, "models/model.litertlm")

        /** Frees the model from RAM. Called when a review run ends on lighter modes, so a slow phone gets its memory back. */
        suspend fun release() = holderLock.withLock { runCatching { engine?.close() }; engine = null; enginePath = null }
    }
}

/**
 * Any OpenAI-compatible /chat/completions endpoint: a free-tier cloud API, or a server you run yourself
 * (Ollama, llama.cpp, the LiteRT-LM CLI's OpenAI-compatible server, LM Studio) on this phone or your LAN.
 */
class OpenAiCompatProvider(private val baseUrl: String, private val model: String, private val apiKey: String) : AiProvider {
    override val label = "API: " + runCatching { URL(baseUrl).host }.getOrDefault("custom")
    override val isRemote = AiEndpoints.isRemote(baseUrl)

    override suspend fun complete(system: String, user: String): String = withContext(Dispatchers.IO) {
        AiEndpoints.validate(baseUrl)?.let { throw IllegalArgumentException(it) }
        val conn = (URL(baseUrl.trimEnd('/') + "/chat/completions").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 15_000; readTimeout = 60_000; doOutput = true
            instanceFollowRedirects = false // never forward the key to another host
            setRequestProperty("Content-Type", "application/json")
            if (apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer $apiKey")
        }
        val body = JSONObject().put("model", model).put("temperature", 0).put("max_tokens", 160).put("messages", JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", user)))
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw AiHttpException(code, text.take(160))
            JSONObject(text).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
        } finally { conn.disconnect() }
    }
}

object ProviderRegistry {
    /** Null means "bundled keyword AI only". Remote providers require the full build AND the network master switch. */
    fun resolve(ctx: Context, s: AppSettings): AiProvider? = when (s.aiProvider) {
        "ondevice" -> LiteRtLmProvider.modelFile(ctx).takeIf { it.exists() }?.let { LiteRtLmProvider(ctx, it.path) }
        "remote" -> if (BuildConfig.REMOTE_AI && s.aiNetworkAllowed && AiEndpoints.validate(s.aiRemote.baseUrl) == null && s.aiRemote.model.isNotBlank())
            OpenAiCompatProvider(s.aiRemote.baseUrl, s.aiRemote.model, Secrets.decrypt(s.aiRemote.keyEnc)) else null
        else -> null
    }
}
