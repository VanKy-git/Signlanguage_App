package com.mobile.signlanguagehelp

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.util.Log
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import okhttp3.*
import org.json.JSONObject
import java.util.*

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var tvStatus: TextView
    private lateinit var tvTop1Word: TextView
    private lateinit var tvTop1Conf: TextView
    private lateinit var tvTop2Word: TextView
    private lateinit var tvTop2Conf: TextView
    private lateinit var tvTop3Word: TextView
    private lateinit var tvTop3Conf: TextView
    private lateinit var tvKeywords: TextView
    private lateinit var tvTranslation: TextView
    private lateinit var etServerIp: EditText
    private lateinit var btnConnect: Button
    private lateinit var btnSpeak: ImageButton
    private lateinit var rvHistory: RecyclerView
    private lateinit var wvCamera: android.webkit.WebView

    private var webSocket: WebSocket? = null
    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var historyAdapter: HistoryAdapter? = null
    private val historyList = mutableListOf<HistoryItem>()

    private val speechResultLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK && result.data != null) {
            val results = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            if (!results.isNullOrEmpty()) {
                val spokenText = results[0]
                tvTranslation.text = spokenText
                tvTranslation.setTextColor(android.graphics.Color.parseColor("#38BDF8"))
                
                // Thêm vào history
                historyAdapter?.addItem(HistoryItem(spokenText, "VOICE"))
                rvHistory.scrollToPosition(0)
            }
        }
    }

    // IP mặc định
    private var currentServerIp = "192.168.1.20"
    private val SERVER_URL get() = "ws://$currentServerIp:8000/ws/sign-language"

    private val CHANNEL_ID = "sign_ai_notifications"
    private val NOTIFICATION_ID = 101

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        createNotificationChannel()
        requestNotificationPermission()

        // Ánh xạ UI
        tvStatus = findViewById(R.id.tvStatus)
        tvTop1Word = findViewById(R.id.tvTop1Word)
        tvTop1Conf = findViewById(R.id.tvTop1Conf)
        tvTop2Word = findViewById(R.id.tvTop2Word)
        tvTop2Conf = findViewById(R.id.tvTop2Conf)
        tvTop3Word = findViewById(R.id.tvTop3Word)
        tvTop3Conf = findViewById(R.id.tvTop3Conf)
        tvKeywords = findViewById(R.id.tvKeywords)
        tvTranslation = findViewById(R.id.tvTranslation)
        etServerIp = findViewById(R.id.etServerIp)
        btnConnect = findViewById(R.id.btnConnect)
        btnSpeak = findViewById(R.id.btnSpeak)
        rvHistory = findViewById(R.id.rvHistory)
        wvCamera = findViewById(R.id.wvCamera)

        etServerIp.setText(currentServerIp)

        // Cấu hình WebView
        setupWebView()

        // Cấu hình History RecyclerView
        historyAdapter = HistoryAdapter(historyList)
        rvHistory.layoutManager = LinearLayoutManager(this)
        rvHistory.adapter = historyAdapter

        // Khởi tạo Loa
        tts = TextToSpeech(this, this)

        // Khởi tạo Speech Recognizer
        initSpeechRecognizer()

        // Xử lý nút Kết nối/Sync IP
        btnConnect.setOnClickListener {
            val newIp = etServerIp.text.toString().trim()
            if (newIp.isNotEmpty()) {
                currentServerIp = newIp
                webSocket?.close(1000, "Switching IP")
                connectWebSocket()
                loadCameraStream()
                Toast.makeText(this, "Connecting to $newIp...", Toast.LENGTH_SHORT).show()
            }
        }

        // Xử lý nút Micro (Speech to Text)
        btnSpeak.setOnClickListener {
            startListening()
        }

        // Kết nối Server sau một khoảng trễ nhỏ để UI sẵn sàng
        tvStatus.postDelayed({
            connectWebSocket()
            loadCameraStream()
        }, 500)
    }

    private fun setupWebView() {
        wvCamera.apply {
            webViewClient = android.webkit.WebViewClient()
            settings.apply {
                javaScriptEnabled = true
                loadWithOverviewMode = true
                useWideViewPort = true
                setSupportZoom(false)
            }
        }
    }

    private fun loadCameraStream() {
        val streamUrl = "http://$currentServerIp:8000/video_feed"
        wvCamera.loadUrl(streamUrl)
    }

    private fun initSpeechRecognizer() {
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
            speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    tvTranslation.text = "Listening..."
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    tvTranslation.text = "Error listening. Try again."
                }
                override fun onResults(results: Bundle?) {
                    val data = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    if (!data.isNullOrEmpty()) {
                        val spokenText = data[0]
                        tvTranslation.text = spokenText
                        tvTranslation.setTextColor(android.graphics.Color.parseColor("#38BDF8")) // Màu xanh cho lời nói
                        
                        // Thêm vào history
                        historyAdapter?.addItem(HistoryItem(spokenText, "VOICE"))
                        rvHistory.scrollToPosition(0)
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
    }

    private fun startListening() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toString())
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Say something...")
        }
        try {
            speechResultLauncher.launch(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Speech recognition not available", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val result = tts?.setLanguage(Locale.US)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                Log.e("TTS", "English language is not supported or missing data!")
                runOnUiThread {
                    Toast.makeText(this, "Your device is missing English TTS data. Please check Settings.", Toast.LENGTH_LONG).show()
                }
            } else {
                Log.d("TTS", "TTS English is ready")
            }
        } else {
            Log.e("TTS", "TTS Initialization failed!")
        }
    }

    private fun connectWebSocket() {
        val client = OkHttpClient()
        val request = Request.Builder().url(SERVER_URL).build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                runOnUiThread {
                    tvStatus.text = "🟢 Đã kết nối"
                    tvStatus.setTextColor(android.graphics.Color.parseColor("#34D399"))
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runOnUiThread { handleServerMessage(text) }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.e("WebSocket", "Lỗi kết nối: ${t.message}")
                t.printStackTrace()
                
                runOnUiThread {
                    tvStatus.text = "🔴 Lỗi kết nối: ${t.message}"
                    tvStatus.setTextColor(android.graphics.Color.parseColor("#F87171"))
                }
                // Tự động thử kết nối lại sau 3 giây mà không làm treo thread của OkHttp
                Timer().schedule(object : TimerTask() {
                    override fun run() {
                        connectWebSocket()
                    }
                }, 3000)
            }
        })
    }

    private fun handleServerMessage(jsonString: String) {
        try {
            val json = JSONObject(jsonString)
            val event = json.optString("event")

            if (event == "word_detected") {
                // Xử lý mảng Keywords
                val keywordsArray = json.getJSONArray("keywords")
                val keywordsList = mutableListOf<String>()
                for (i in 0 until keywordsArray.length()) keywordsList.add(keywordsArray.getString(i))
                tvKeywords.text = keywordsList.joinToString(" ➔ ")

                // Reset vùng dịch
                tvTranslation.text = "Đang chờ ngắt câu..."
                tvTranslation.setTextColor(android.graphics.Color.parseColor("#94A3B8"))

                // Xử lý Top 3 (Do server mới gửi về)
                if (json.has("top3")) {
                    val top3Array = json.getJSONArray("top3")

                    if (top3Array.length() > 0) {
                        val obj1 = top3Array.getJSONObject(0)
                        tvTop1Word.text = obj1.getString("word")
                        tvTop1Conf.text = "${(obj1.getDouble("confidence") * 100).toInt()}%"
                    }
                    if (top3Array.length() > 1) {
                        val obj2 = top3Array.getJSONObject(1)
                        tvTop2Word.text = obj2.getString("word")
                        tvTop2Conf.text = "${(obj2.getDouble("confidence") * 100).toInt()}%"
                    }
                    if (top3Array.length() > 2) {
                        val obj3 = top3Array.getJSONObject(2)
                        tvTop3Word.text = obj3.getString("word")
                        tvTop3Conf.text = "${(obj3.getDouble("confidence") * 100).toInt()}%"
                    }
                }
            }
            else if (event == "translation_success") {
                val sentence = json.getString("natural_sentence")
                Log.d("TTS_DEBUG", "Câu nhận được từ Server: $sentence")

                // Cập nhật UI
                tvTranslation.text = sentence
                tvTranslation.setTextColor(android.graphics.Color.parseColor("#FFFFFF"))

                // Xóa queue từ khóa
                tvKeywords.text = "Chưa có tín hiệu..."

                // Thêm vào history
                historyAdapter?.addItem(HistoryItem(sentence, "SIGN LANGUAGE"))
                rvHistory.scrollToPosition(0)

                // HIỂN THỊ NOTIFICATION
                showNotification(sentence)

                // RUNG THÔNG BÁO
                triggerVibration()

                // ĐỌC RA LOA (Set to English)
                tts?.language = Locale.US
                val speakResult = tts?.speak(sentence, TextToSpeech.QUEUE_FLUSH, null, "UtteranceID")

                if (speakResult == TextToSpeech.ERROR) {
                    Log.e("TTS", "Lỗi khi gọi hàm speak")
                }
            }
        } catch (e: Exception) {
            Log.e("JSON_ERROR", "Lỗi parse JSON: ${e.message}")
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "SignAI Translation"
            val descriptionText = "Notifications for translated sentences"
            val importance = NotificationManager.IMPORTANCE_HIGH
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
            }
            val notificationManager: NotificationManager =
                getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ActivityCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 102)
            }
        }
    }

    private fun showNotification(message: String) {
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher) // Bạn có thể thay bằng icon khác
            .setContentTitle("New Translation")
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)

        with(NotificationManagerCompat.from(this)) {
            if (ActivityCompat.checkSelfPermission(this@MainActivity, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                notify(NOTIFICATION_ID, builder.build())
            }
        }
    }

    private fun triggerVibration() {
        val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            vibrator.vibrate(200)
        }
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        webSocket?.close(1000, "App closed")
        super.onDestroy()
    }
}