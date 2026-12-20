package com.example.jarvis

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.concurrent.thread

class JarvisService : Service(), TextToSpeech.OnInitListener {

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isAwaitingCommand = false

    // Google AI Studio'dan aldığın ücretsiz API anahtarını buraya yapıştır:
    private val geminiApiKey = AQ.Ab8RN6JXx32MNUN9MDyFBq6848Q9cwQuWo0sjnxA97hDzf4vpg

    override fun onCreate() {
        super.onCreate()
        tts = TextToSpeech(this, this)
        startForegroundNotification()
        initSpeechRecognizer()
        startListeningLoop()
    }

    private fun startForegroundNotification() {
        val channelId = "jarvis_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Jarvis Dinleme Servisi",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Jarvis Aktif")
            .setContentText("Seslenmeni bekliyorum patron...")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .build()

        startForeground(1, notification)
    }

    private fun initSpeechRecognizer() {
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val spoken = matches?.firstOrNull()?.lowercase(Locale("tr", "TR")) ?: ""

                if (!isAwaitingCommand) {
                    if (spoken.contains("jarvis") || spoken.contains("carvis")) {
                        isAwaitingCommand = true
                        speak("Efendim patron, seni dinliyorum.") {
                            startListeningLoop()
                        }
                        return
                    }
                } else {
                    isAwaitingCommand = false
                    handleCommand(spoken)
                    return
                }
                startListeningLoop()
            }

            override fun onError(error: Int) {
                isAwaitingCommand = false
                mainHandler.postDelayed({ startListeningLoop() }, 500)
            }

            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
    }

    private fun startListeningLoop() {
        mainHandler.post {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "tr-TR")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            try {
                speechRecognizer?.startListening(intent)
            } catch (_: Exception) {
            }
        }
    }

    private fun handleCommand(command: String) {
        if (command.contains("toptop") || command.contains("top top")) {
            speak("TopTop açılıyor patron.") { startListeningLoop() }
            openAppByName("toptop")
            return
        }
        askGemini(command)
    }

    private fun openAppByName(target: String) {
        val pm = packageManager
        val apps = pm.getInstalledApplications(0)
        val match = apps.firstOrNull { app ->
            pm.getApplicationLabel(app).toString().lowercase(Locale.ROOT).contains(target)
        }
        val launchIntent = match?.let { pm.getLaunchIntentForPackage(it.packageName) }
        launchIntent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (launchIntent != null) startActivity(launchIntent)
    }

    private fun askGemini(prompt: String) {
        thread {
            try {
                val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$geminiApiKey")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    setRequestProperty("Content-Type", "application/json")
                    doOutput = true
                }
                val body = JSONObject().apply {
                    put("contents", JSONArray().put(
                        JSONObject().put("parts", JSONArray().put(
                            JSONObject().put("text", "Sen Jarvis adında Türkçe konuşan, kısa ve net cevap veren bir sesli asistansın. Kullanıcıya 'patron' diye hitap et. Soru: $prompt")
                        ))
                    ))
                }
                OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }
                val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val reply = json.getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .getString("text")

                speak(reply) { startListeningLoop() }
            } catch (_: Exception) {
                speak("Bağlantıda bir sorun oluştu patron.") { startListeningLoop() }
            }
        }
    }

    private fun speak(text: String, onDone: (() -> Unit)? = null) {
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_utterance")
        if (onDone != null) {
            mainHandler.postDelayed(onDone, 2500)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("tr", "TR")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        speechRecognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
