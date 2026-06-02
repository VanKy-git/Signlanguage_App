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
import android.view.View
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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
    private lateinit var tvCurrentWordLarge: TextView
    private lateinit var tvConfidenceLine: TextView
    private lateinit var tvTop1Small: TextView
    private lateinit var tvTop2Small: TextView
    private lateinit var tvTop3Small: TextView
    private lateinit var tvKeywords: TextView
    private lateinit var tvTranslation: TextView
    private lateinit var etServerIp: EditText
    private lateinit var btnConnect: Button
    private lateinit var btnSpeak: ImageButton
    private lateinit var rvHistory: RecyclerView
    private lateinit var wvCamera: WebView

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
                addHistoryItem(spokenText, "VOICE")
            }
        }
    }

    private var currentServerIp = "192.168.1.20"
    private val SERVER_WS_URL get() = "ws://$currentServerIp:8000/ws/sign-language"
    private val SERVER_STREAM_URL get() = "http://$currentServerIp:8000/video_feed"

    private val CHANNEL_ID = "sign_ai_notifications"
    private val NOTIFICATION_ID = 101

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        createNotificationChannel()
        requestNotificationPermission()

        // Ánh xạ UI
        tvStatus = findViewById(R.id.tvStatus)
        tvCurrentWordLarge = findViewById(R.id.tvCurrentWordLarge)
        tvConfidenceLine = findViewById(R.id.tvConfidenceLine)
        tvTop1Small = findViewById(R.id.tvTop1Small)
        tvTop2Small = findViewById(R.id.tvTop2Small)
        tvTop3Small = findViewById(R.id.tvTop3Small)
        tvKeywords = findViewById(R.id.tvKeywords)
        tvTranslation = findViewById(R.id.tvTranslation)
        etServerIp = findViewById(R.id.etServerIp)
        btnConnect = findViewById(R.id.btnConnect)
        btnSpeak = findViewById(R.id.btnSpeak)
        rvHistory = findViewById(R.id.rvHistory)
        wvCamera = findViewById(R.id.wvCamera)

        etServerIp.setText(currentServerIp)

        setupWebView()

        historyAdapter = HistoryAdapter(historyList)
        rvHistory.layoutManager = LinearLayoutManager(this)
        rvHistory.adapter = historyAdapter

        tts = TextToSpeech(this, this)
        initSpeechRecognizer()

        btnConnect.setOnClickListener {
            val newIp = etServerIp.text.toString().trim()
            if (newIp.isNotEmpty()) {
                currentServerIp = newIp
                webSocket?.close(1000, "Switching IP")
                connectWebSocket()
                wvCamera.loadUrl(SERVER_STREAM_URL)
                Toast.makeText(this, "Đang đồng bộ hệ thống: $newIp", Toast.LENGTH_SHORT).show()
            }
        }

        btnSpeak.setOnClickListener { startListening() }

        tvStatus.postDelayed({ 
            connectWebSocket() 
            wvCamera.loadUrl(SERVER_STREAM_URL)
        }, 500)
    }

    private fun setupWebView() {
        wvCamera.apply {
            setLayerType(View.LAYER_TYPE_HARDWARE, null)
            webViewClient = WebViewClient()
            settings.apply {
                javaScriptEnabled = true
                loadWithOverviewMode = true
                useWideViewPort = true
                setSupportZoom(false) 
                builtInZoomControls = false
                displayZoomControls = false
                cacheMode = WebSettings.LOAD_NO_CACHE
                domStorageEnabled = true
            }
        }
    }

    private fun connectWebSocket() {
        val client = OkHttpClient()
        val request = Request.Builder().url(SERVER_WS_URL).build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                runOnUiThread {
                    tvStatus.text = "🟢 Hệ thống Online"
                    tvStatus.setTextColor(android.graphics.Color.parseColor("#34D399"))
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                runOnUiThread { handleServerMessage(text) }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                runOnUiThread {
                    tvStatus.text = "🔴 Mất kết nối Server"
                    tvStatus.setTextColor(android.graphics.Color.parseColor("#F87171"))
                }
                Timer().schedule(object : TimerTask() { override fun run() { connectWebSocket() } }, 5000)
            }
        })
    }

    private fun handleServerMessage(jsonString: String) {
        try {
            val json = JSONObject(jsonString)
            val event = json.optString("event")

            if (event == "word_detected") {
                // Hiển thị chuỗi từ khóa theo cấu trúc cộng: A + B + C
                val keywordsArray = json.getJSONArray("keywords")
                val keywordsList = mutableListOf<String>()
                for (i in 0 until keywordsArray.length()) keywordsList.add(keywordsArray.getString(i))
                
                if (keywordsList.isNotEmpty()) {
                    tvKeywords.text = keywordsList.joinToString(" + ")
                } else {
                    tvKeywords.text = "Đang chờ từ khóa..."
                }

                // Hiển thị Top 3 dự đoán
                if (json.has("top3")) {
                    val top3Array = json.getJSONArray("top3")
                    
                    // Cập nhật khung chính (Top 1)
                    if (top3Array.length() > 0) {
                        val obj1 = top3Array.getJSONObject(0)
                        val word1 = obj1.getString("word")
                        val conf1 = (obj1.getDouble("confidence") * 100).toInt()
                        tvCurrentWordLarge.text = word1
                        tvConfidenceLine.text = "Độ tin cậy: $conf1%"
                        tvTop1Small.text = "1. $word1"
                    } else {
                        tvTop1Small.text = "1. ---"
                    }

                    // Cập nhật Top 2
                    if (top3Array.length() > 1) {
                        val obj2 = top3Array.getJSONObject(1)
                        tvTop2Small.text = "2. ${obj2.getString("word")}"
                    } else {
                        tvTop2Small.text = "2. ---"
                    }

                    // Cập nhật Top 3
                    if (top3Array.length() > 2) {
                        val obj3 = top3Array.getJSONObject(2)
                        tvTop3Small.text = "3. ${obj3.getString("word")}"
                    } else {
                        tvTop3Small.text = "3. ---"
                    }
                }
            } else if (event == "translation_success") {
                val sentence = json.getString("natural_sentence")
                
                // Cập nhật text dịch
                tvTranslation.text = "Dịch: $sentence"
                
                // Xóa nội dung khung dự đoán và chuỗi cộng dồn khi đã thành câu
                tvCurrentWordLarge.text = "---"
                tvConfidenceLine.text = "Đã hoàn thành câu"
                tvTop1Small.text = "1. ---"
                tvTop2Small.text = "2. ---"
                tvTop3Small.text = "3. ---"
                tvKeywords.text = "Sẵn sàng cho câu mới"

                // Thêm vào lịch sử (có kiểm tra trùng lặp)
                addHistoryItem(sentence, "SIGN LANGUAGE")
                
                rvHistory.scrollToPosition(0)
                showNotification(sentence)
                triggerVibration()
                tts?.speak(sentence, TextToSpeech.QUEUE_FLUSH, null, "ID")
            }
        } catch (e: Exception) { Log.e("JSON", "Lỗi xử lý dữ liệu: ${e.message}") }
    }

    private fun addHistoryItem(content: String, type: String) {
        // Kiểm tra nếu câu mới giống hệt câu cuối cùng trong lịch sử thì không thêm (Tránh trùng lặp)
        if (historyList.isNotEmpty() && historyList[0].text == content) {
            return
        }
        historyAdapter?.addItem(HistoryItem(content, type))
    }

    private fun initSpeechRecognizer() {
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        }
    }

    private fun startListening() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
        }
        speechResultLauncher.launch(intent)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) tts?.setLanguage(Locale.getDefault())
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "SignAI", NotificationManager.IMPORTANCE_HIGH)
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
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
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Dịch ngôn ngữ ký hiệu")
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
        NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, builder.build())
    }

    private fun triggerVibration() {
        val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            v.vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            v.vibrate(200)
        }
    }

    override fun onDestroy() {
        tts?.shutdown()
        webSocket?.close(1000, "App closed")
        wvCamera.destroy()
        super.onDestroy()
    }
}
