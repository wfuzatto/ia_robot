package br.com.iarobot

import android.Manifest
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.os.*
import android.speech.*
import android.speech.tts.*
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.*
import java.io.File
import java.util.Locale
import java.time.LocalTime
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

class MainActivity : ComponentActivity() {
    companion object {
        private val worker = LocalBrainRuntime.worker
        private const val MESS_CADENCE_VERSION = 1
        private const val MESS_INTERVAL_MS = 24 * 60 * 60 * 1_000L
        private const val DIRECT_LISTEN_WINDOW_MS = 15_000L
        private const val PROXIMITY_HOLD_MS = 650L
        private const val PROXIMITY_COOLDOWN_MS = 15_000L
        private const val PROXIMITY_MIN_LIGHT_LUX = 2f
        private const val PROXIMITY_LIGHT_FRESH_MS = 5_000L
    }
    private val cameraWorker = Executors.newSingleThreadExecutor()
    private val handler=Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("robot",MODE_PRIVATE) }
    private val localMemory by lazy { LocalMemory(this) }
    private var companionState: CompanionState?=null
    private val companion: CompanionState get() = companionState ?: loadCompanionState().also { companionState=it }
    private fun loadCompanionState() = CompanionState(
            SystemClock.uptimeMillis(),
            prefs.getInt("dailyMood", 65),
            prefs.getInt("dailyAnnoyances", 0),
            prefs.getLong("dailyMoodUpdatedAt", System.currentTimeMillis()),
            prefs.getString("dailyMoodEvents", "").orEmpty(),
            prefs.getLong("dailyLastConversationAt", System.currentTimeMillis())
        )
    private val sensorManager by lazy { getSystemService(SENSOR_SERVICE) as SensorManager }
    private val modelFile by lazy { File(filesDir,"model.gguf") }
    private lateinit var face: RobotFace
    private lateinit var status: TextView
    private lateinit var response: TextView
    private lateinit var moodDonut: MoodDonutView
    private lateinit var controls: LinearLayout
    private lateinit var modeButton: Button
    private lateinit var talkButton: Button
    private lateinit var textButton: Button
    private lateinit var modelButton: Button
    private lateinit var stopButton: Button
    private var mode=CompanionMode.IA
    private var busy=false
    private var ready=false
    private var loadingModel=false
    private var allowVoiceWhileLoading=false
    private var pendingQuestion:String?=null
    private var dead=false
    private var cancelled=false
    private var lastTouch=SystemClock.uptimeMillis()
    private var lastFace=0L
    private var cameraProvider: ProcessCameraProvider?=null
    private var detector: FaceDetector?=null
    private var cameraEnabled=false
    private var cameraEpoch=0
    private var voiceReceiverRegistered=false
    private var listening=false
    private var voiceEnabled=true
    private var lastVoicePartial="(nenhum)"
    private var lastVoiceFinal="(nenhum)"
    private var lastVoicePartialAt=0L
    private var lastVoiceFinalAt=0L
    private val directListenWindow=DirectListenWindow(DIRECT_LISTEN_WINDOW_MS)
    private val directListenTimeout=Runnable {
        if(directListenWindow.expire(SystemClock.uptimeMillis())) {
            if(resumed) restoreVoiceStandbyStatus()
        }
    }
    private var temporaryStatusGeneration=0L
    private var resumed=false
    private var resumeCameraAfterInference=false
    private var lightLux=0f
    private var lastLightSampleAt=0L
    private var hasLightSensor=false
    private var sleeping=false
    private var awakeOverrideUntil=0L
    private var lastAcceleration=0f
    private var tiltArmed=true
    private var lastSlipAt=0L
    private var annoyanceHideTriggered=false
    private var hideFaceUntil=0L
    private var slipTone:ToneGenerator?=null
    private var hasMess=false
    private var nextMessAt=0L
    private var lastShakeAt=0L
    private var resumeCameraAfterSleep=false
    private var proximityRegistered=false
    private var proximityNear=false
    private val proximityGate=ProximityGestureGate(PROXIMITY_HOLD_MS,PROXIMITY_COOLDOWN_MS)
    private val proximityReaction=Runnable {
        val now=SystemClock.uptimeMillis()
        if(proximityGate.confirm(now,canCompleteProximityGesture())) {
            companion.affection(now); persistDailyMood()
            face.expression=Expression.HAPPY
            showTransientReaction("Oi! Chegou pertinho!")
            status.text="Tamagotchi · carinho por proximidade"
            playCompanionTone()
        }
    }
    private val sensorListener=object:SensorEventListener {
        override fun onSensorChanged(event:SensorEvent) {
            val now=SystemClock.uptimeMillis()
            if(event.sensor.type==Sensor.TYPE_LIGHT) {
                lightLux=event.values.firstOrNull() ?: 0f
                lastLightSampleAt=now
                if(sleeping && lightLux>=20f) wakeFromSensor("A luz acendeu")
            } else if(event.sensor.type==Sensor.TYPE_ACCELEROMETER) {
                val magnitude=sqrt(event.values[0]*event.values[0]+event.values[1]*event.values[1]+event.values[2]*event.values[2])
                val movement=if(lastAcceleration==0f) 0f else abs(magnitude-lastAcceleration)
                lastAcceleration=magnitude
                val horizontalGravity=when(windowManager.defaultDisplay.rotation) {
                    android.view.Surface.ROTATION_90 -> -event.values[1]
                    android.view.Surface.ROTATION_270 -> event.values[1]
                    else -> event.values[0]
                }
                if(abs(horizontalGravity)<3.5f) tiltArmed=true
                if(tiltArmed && abs(horizontalGravity)>5.5f && now-lastSlipAt>1_800L) {
                    tiltArmed=false; lastSlipAt=now
                    if(!sleeping && !busy) reactToSlip(if(horizontalGravity<0f) -1f else 1f)
                }
                if(movement>6.0f && now-lastShakeAt>1200L) {
                    lastShakeAt=now
                    if(sleeping) wakeFromSensor("Ei! Senti um chacoalhão")
                    else { companion.wake(now); persistDailyMood(); face.expression=Expression.SURPRISED; status.text="Senti um chacoalhão!" }
                }
            } else if(event.sensor.type==Sensor.TYPE_PROXIMITY) {
                val distance=event.values.firstOrNull() ?: event.sensor.maximumRange
                val near=distance < event.sensor.maximumRange
                if(!near) {
                    proximityNear=false
                    proximityGate.endNear()
                    handler.removeCallbacks(proximityReaction)
                } else if(!proximityNear) {
                    proximityNear=true
                    if(proximityGate.beginNear(now,canStartProximityGesture(now))) {
                        handler.postDelayed(proximityReaction,PROXIMITY_HOLD_MS)
                    } else proximityNear=false
                }
            }
        }
        override fun onAccuracyChanged(sensor:Sensor?,accuracy:Int) = Unit
    }
    private var voiceRetryDelay=500L
    private var speaking=false
    private var tts: TextToSpeech?=null
    private var ttsReady=false
    private var replySequence=0L
    private var replyWatchdog:Runnable?=null
    @Volatile private var activeReplyUtterance:String?=null
    private var lastMetrics="Nenhum teste executado."
    private var lastMoodSaveAt=0L
    private var reactionMessageGeneration=0L
    private var reactionMessageReset:Runnable?=null
    private val pickModel=registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri==null || busy) return@registerForActivityResult
        busy=true; ready=false; loadingModel=true; allowVoiceWhileLoading=false; pendingQuestion=null
        face.expression=Expression.THINKING; status.text="Importando modelo..."
        worker.execute {
            val tmp=File(filesDir,"import.gguf")
            try {
                contentResolver.openInputStream(uri).use { input ->
                    requireNotNull(input) { "Arquivo indisponível." }
                    tmp.outputStream().use { output ->
                        val buffer=ByteArray(1024*1024)
                        var total=0L
                        while(true) {
                            val n=input.read(buffer); if(n<0) break
                            total+=n
                            require(total<=2_000_000_000L) { "Modelo maior que 2 GB; use um GGUF pequeno." }
                            output.write(buffer,0,n)
                        }
                    }
                }
                val magic=ByteArray(4)
                tmp.inputStream().use { require(it.read(magic)==4 && String(magic,Charsets.US_ASCII)=="GGUF") {"Arquivo não é GGUF."} }
                if(modelFile.exists()) modelFile.delete()
                check(tmp.renameTo(modelFile)) { "Não foi possível salvar o modelo." }
                LocalBrainRuntime.load(modelFile, forceReload=true)
                ui {
                    ready=true; busy=false; loadingModel=false
                    status.text=if(listening) "Escutando — diga Ei, "+prefs.getString("name","Nilo") else "Modelo pronto · iniciando escuta"
                    face.expression=Expression.HAPPY
                    val pending=pendingQuestion; pendingQuestion=null
                    if(pending!=null) ask(pending) else scheduleListen(500)
                }
            } catch(t: Throwable) {
                tmp.delete()
                ui {
                    ready=false; busy=false; loadingModel=false; pendingQuestion=null
                    status.text="Falha ao carregar o cérebro: "+(t.message ?: t.javaClass.simpleName)
                    face.expression=Expression.SAD; scheduleListen()
                }
            }
        }
    }
    private val microphonePermission=registerForActivityResult(ActivityResultContracts.RequestPermission()) { if(it) listen() else { voiceEnabled=false; status.text="Microfone não autorizado" } }
    private val notificationPermission=registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val voiceReceiver=object:android.content.BroadcastReceiver() {
        override fun onReceive(context:android.content.Context?, received:Intent?) {
            val intent=received ?: return
            when(intent.action) {
                VoiceForegroundService.ACTION_READY -> if(voiceEnabled && resumed && (!busy || allowVoiceWhileLoading) && !sleeping) {
                    val microphoneSilenced=prefs.getBoolean(VoiceForegroundService.KEY_MICROPHONE_SILENCED,false)
                    listening=!microphoneSilenced
                    face.expression=if(microphoneSilenced) Expression.NORMAL else Expression.LISTENING
                    if(directListenWindow.isOpen(SystemClock.uptimeMillis())) scheduleDirectListenTimeout()
                    status.text=when {
                        microphoneSilenced -> "Microfone silenciado pelo Android · aguardando liberação"
                        directListenWindow.isOpen(SystemClock.uptimeMillis()) -> "Fale agora"
                        allowVoiceWhileLoading -> "Carregando cérebro · pode me chamar"
                        else -> "Escutando — diga Ei, "+prefs.getString("name","Nilo")
                    }
                }
                VoiceForegroundService.ACTION_TEXT -> {
                    val text=intent.getStringExtra(VoiceForegroundService.EXTRA_MESSAGE).orEmpty()
                    lastVoiceFinal=text.ifBlank { "(vazio)" }
                    lastVoiceFinalAt=SystemClock.elapsedRealtime()
                    if(voiceEnabled && resumed && !speaking && !sleeping) {
                        if(!busy || allowVoiceWhileLoading) processRecognizedSpeech(text)
                        else if(!loadingModel) {
                            val direct=directListenWindow.isOpen(SystemClock.uptimeMillis())
                            val command=Behavior.commandForListening(text,prefs.getString("name","Nilo").orEmpty(),direct)
                            if(direct && command!=null) clearDirectListen()
                            if(!command.isNullOrBlank()) {
                                val current=pendingQuestion
                                if(current==null || (command.length>current.length && command.startsWith(current, ignoreCase=true))) {
                                    pendingQuestion=command
                                    status.text="Ouvi outro pedido · respondo assim que terminar"
                                }
                            }
                        }
                    }
                }
                VoiceForegroundService.ACTION_PARTIAL -> if(mode==CompanionMode.IA && resumed && !sleeping) {
                    val text=intent.getStringExtra(VoiceForegroundService.EXTRA_MESSAGE).orEmpty()
                    if(text.isNotBlank()) {
                        lastVoicePartial=text
                        lastVoicePartialAt=SystemClock.elapsedRealtime()
                        val direct=directListenWindow.isOpen(SystemClock.uptimeMillis())
                        val name=prefs.getString("name","Nilo").orEmpty()
                        if(!busy && !speaking && (direct || Behavior.commandForListening(text,name,false)!=null)) {
                            status.text="Ouvindo: ${text.take(65)}"
                        }
                    }
                }
                VoiceForegroundService.ACTION_BACKGROUND_ANSWER -> {
                    setResponse(intent.getStringExtra(VoiceForegroundService.EXTRA_MESSAGE).orEmpty())
                    status.text="Resposta local · ${lastMetrics}"
                    face.expression=Expression.HAPPY
                }
                VoiceForegroundService.ACTION_SENSOR_WAKE -> {
                    setResponse(intent.getStringExtra(VoiceForegroundService.EXTRA_MESSAGE).orEmpty())
                    status.text="Acordado pelo sensor"
                    face.expression=Expression.SURPRISED
                }
                VoiceForegroundService.ACTION_ERROR -> {
                    listening=false; face.expression=Expression.NORMAL
                    status.text=intent.getStringExtra(VoiceForegroundService.EXTRA_MESSAGE).orEmpty()
                }
                VoiceForegroundService.ACTION_MICROPHONE_STATE -> {
                    val silenced=intent.getBooleanExtra(VoiceForegroundService.EXTRA_MICROPHONE_SILENCED,false)
                    val active=intent.getBooleanExtra(VoiceForegroundService.EXTRA_MICROPHONE_ACTIVE,false)
                    if(voiceEnabled && resumed && mode==CompanionMode.IA && !sleeping) {
                        if(silenced && active) {
                            listening=false
                            face.expression=Expression.NORMAL
                            status.text="Microfone silenciado pelo Android · aguardando liberação"
                        } else if(active && !busy && !speaking) {
                            listening=true
                            face.expression=Expression.LISTENING
                            restoreVoiceStandbyStatus()
                        }
                    }
                }
                VoiceForegroundService.ACTION_STOPPED -> if(!voiceEnabled) {
                    listening=false
                    status.text=when {
                        sleeping -> "Dormindo"
                        mode==CompanionMode.TAMAGOTCHI -> "Tamagotchi · toque para brincar"
                        else -> "Escuta pausada"
                    }
                }
            }
        }
    }
    private val cameraPermission=registerForActivityResult(ActivityResultContracts.RequestPermission()) { if(it) startCamera() else status.text="Câmera não autorizada" }
    private val ticker=object:Runnable {
        override fun run() {
            val now=SystemClock.uptimeMillis()
            val shouldSleep=shouldSleepNow(now)
            if(shouldSleep!=sleeping) setSleeping(shouldSleep)
            val mood=companion.view(now,sleeping)
            val emotionColor=when(mood.feeling) {
                Feeling.ANGRY -> Color.rgb(255,75,86)
                Feeling.STRESSED -> Color.rgb(255,180,70)
                Feeling.SLEEPING -> Color.rgb(125,145,200)
                Feeling.HAPPY -> Color.rgb(80,220,160)
                else -> Color.rgb(85,190,220)
            }
            val wallNow=System.currentTimeMillis()
            val dailyMood=companion.dailyView(wallNow)
            if(dailyMood.annoyances<15) annoyanceHideTriggered=false
            if(dailyMood.annoyances>=15 && !annoyanceHideTriggered) {
                annoyanceHideTriggered=true
                hideFaceUntil=now+10_000L
                showTransientReaction("Chega! Vou me esconder um pouquinho.")
                status.text="Nilo se escondeu por 10 segundos · ainda estou ouvindo"
                if(ttsReady && !busy) speak("Ih, vou me esconder!") else playSlipSqueak()
            }
            if(hideFaceUntil>0L && now>=hideFaceUntil) {
                hideFaceUntil=0L
                if(status.text.startsWith("Nilo se escondeu")) status.text="Escutando — diga Ei, "+prefs.getString("name","Nilo")
            }
            face.hidden=now<hideFaceUntil
            val dailyColor=when {
                dailyMood.score<20 -> Color.rgb(255,75,86)
                dailyMood.score<40 -> Color.rgb(255,155,75)
                dailyMood.score<60 -> Color.rgb(100,185,220)
                dailyMood.score<80 -> Color.rgb(90,220,150)
                else -> Color.rgb(180,245,100)
            }
            moodDonut.update(mood.intensity,dailyMood.score,emotionColor,dailyColor)
            moodDonut.contentDescription="Emoção ${mood.feeling.label} ${mood.intensity} por cento; humor do dia ${dailyMood.label} ${dailyMood.score} por cento"
            if(wallNow-lastMoodSaveAt>=60_000L) persistDailyMood(wallNow)
            if(sleeping) { face.expression=Expression.SLEEP; face.gazeX=0f; face.gazeY=0f }
            else {
                val seen=cameraEnabled && now-lastFace<1800
                val idleExpression=if(now-lastTouch>2000) Behavior.idle((now-lastTouch)/1000,seen) else Expression.NORMAL
                face.expression=FaceMood.expression(mood.feeling,busy,listening,speaking,idleExpression)
                if(!seen) { face.gazeX=0f; face.gazeY=0f }
            }
            updateMess()
            handler.postDelayed(this,250)
        }
    }
    private val listenAgain=Runnable {
        val queued=pendingQuestion
        if(queued!=null && ready && !busy) {
            pendingQuestion=null
            ask(queued)
        } else listen()
    }
    private fun ui(action:()->Unit) = runOnUiThread { if(!dead) action() }
    private fun setResponse(text:CharSequence?) {
        reactionMessageGeneration++
        reactionMessageReset?.let(handler::removeCallbacks)
        reactionMessageReset=null
        response.text=text
    }
    private fun showTransientReaction(text:String) {
        reactionMessageReset?.let(handler::removeCallbacks)
        val generation=++reactionMessageGeneration
        response.text=text
        val reset=Runnable {
            if(reactionMessageGeneration==generation && response.text.toString()==text) {
                response.text=""
                reactionMessageReset=null
                reactionMessageGeneration++
            }
        }
        reactionMessageReset=reset
        handler.postDelayed(reset,10_000L)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode=CompanionMode.fromSaved(prefs.getString("companionMode",null))
        voiceEnabled=mode==CompanionMode.IA
        sleeping=prefs.getBoolean("sleeping",false)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility=(View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE)
        val root=FrameLayout(this)
        root.setBackgroundColor(Color.rgb(4,8,15))
        face=RobotFace(this)
        root.addView(face,FrameLayout.LayoutParams(-1,-1))
        val top=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(12),dp(10),dp(16),0) }
        status=TextView(this).apply { text="IA ROBOT · OFFLINE"; textSize=13f; setTextColor(Color.rgb(145,170,190)) }
        response=TextView(this).apply { textSize=16f; setTextColor(Color.WHITE); maxLines=3; gravity=Gravity.CENTER }
        moodDonut=MoodDonutView(this).apply { isClickable=true; setOnClickListener { showMoodDetails() } }
        val header=LinearLayout(this).apply { gravity=Gravity.CENTER_VERTICAL }
        header.addView(moodDonut,LinearLayout.LayoutParams(dp(64),dp(64)))
        header.addView(status,LinearLayout.LayoutParams(0,-2,1f).apply { leftMargin=dp(12) })
        modeButton=Button(this).apply { isAllCaps=false; textSize=11f; setOnClickListener { setMode(if(mode==CompanionMode.IA) CompanionMode.TAMAGOTCHI else CompanionMode.IA) } }
        header.addView(modeButton,LinearLayout.LayoutParams(dp(100),dp(48)))
        top.addView(header); top.addView(response)
        root.addView(top,FrameLayout.LayoutParams(-1,-2,Gravity.TOP))
        controls=LinearLayout(this).apply { gravity=Gravity.CENTER; orientation=LinearLayout.HORIZONTAL; setPadding(dp(6),0,dp(6),dp(8)) }
        talkButton=button("Falar"){
            voiceEnabled=true
            handler.removeCallbacks(directListenTimeout)
            directListenWindow.arm()
            if(listening) scheduleDirectListenTimeout()
            listening=false
            voiceRetryDelay=500L
            if(sleeping) { awakeOverrideUntil=SystemClock.uptimeMillis()+300_000L; setSleeping(false) }
            status.text="Fale agora"
            listen()
        }
        textButton=button("Texto"){askDialog()}
        stopButton=button("Parar"){stopCurrent()}
        modelButton=button("Modelo"){if(!busy) pickModel.launch(arrayOf("*/*"))}
        button("Câmera"){toggleCamera()}
        button("Ajustes"){settings()}
        button("Dados"){diagnostics()}
        refreshModeUi()
        root.addView(controls,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM))
        face.setOnTouchListener { _,event ->
            if(event.action==MotionEvent.ACTION_DOWN) {
                lastTouch=SystemClock.uptimeMillis()
                if(face.hitMess(event.x,event.y)) cleanMess()
                else {
                    val eye=face.eyeAt(event.x,event.y)
                    if(eye!=null) {
                        face.pokeEye(eye); companion.pokeEye(lastTouch); persistDailyMood(); face.expression=Expression.ANGRY
                        showTransientReaction("Ai! Esse olho é meu!")
                        status.text="Olho cutucado · bravo por 10 segundos"
                        speak("Ai! Esse olho é meu!")
                    } else {
                        companion.affection(lastTouch); persistDailyMood(); face.expression=Expression.HAPPY
                        showTransientReaction("Aí sim, carinho aprovado.")
                        speak("Aí sim, carinho aprovado.")
                    }
                }
                true
            } else true
        }
        setContentView(root)
        hasLightSensor=sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)!=null
        hasMess=prefs.getBoolean("hasMess",false)
        face.hasMess=hasMess
        val wallNow=System.currentTimeMillis()
        val savedNextMessAt=prefs.getLong("nextMessAt",0L)
        nextMessAt=when {
            hasMess && savedNextMessAt>0L -> savedNextMessAt
            prefs.getInt("messCadenceVersion",0)<MESS_CADENCE_VERSION -> wallNow+MESS_INTERVAL_MS
            savedNextMessAt>wallNow -> savedNextMessAt
            else -> wallNow+MESS_INTERVAL_MS
        }
        prefs.edit().putInt("messCadenceVersion",MESS_CADENCE_VERSION).putLong("nextMessAt",nextMessAt).apply()
        handler.post(ticker)
        if(mode==CompanionMode.IA) initTts()
        if(mode==CompanionMode.TAMAGOTCHI) status.text="Tamagotchi · toque para brincar"
        else if(!sleeping && prefs.getBoolean("llmEnabled",true) && modelFile.exists()) loadSavedModel() else {
            status.text=when {
                sleeping -> "Dormindo"
                prefs.getBoolean("llmEnabled",true) -> "Importe um GGUF Qwen para ampliar as respostas."
                else -> "Modo IA · respostas programadas"
            }
            listen()
        }
    }
    private fun dp(n:Int)=(n*resources.displayMetrics.density).roundToInt()
    private fun button(label:String,action:()->Unit):Button {
        val result=Button(this).apply {
            text=label; isAllCaps=false; textSize=12f; minWidth=0; minimumWidth=0
            setPadding(dp(7),0,dp(7),0); setTextColor(Color.WHITE)
            backgroundTintList=ColorStateList.valueOf(Color.rgb(25,42,57))
            setOnClickListener { lastTouch=SystemClock.uptimeMillis(); action() }
        }
        controls.addView(result,LinearLayout.LayoutParams(0,dp(44),1f).apply { setMargins(dp(2),0,dp(2),0) })
        return result
    }
    private fun refreshModeUi() {
        modeButton.text="Modo: ${mode.label}"
        val aiVisibility=if(mode==CompanionMode.IA) View.VISIBLE else View.GONE
        talkButton.visibility=aiVisibility
        textButton.visibility=aiVisibility
        stopButton.visibility=aiVisibility
        modelButton.visibility=aiVisibility
    }
    private fun canStartProximityGesture(now:Long):Boolean =
        canCompleteProximityGesture() && lastLightSampleAt>0L && now>=lastLightSampleAt &&
            now-lastLightSampleAt<=PROXIMITY_LIGHT_FRESH_MS && lightLux>=PROXIMITY_MIN_LIGHT_LUX
    private fun canCompleteProximityGesture():Boolean = resumed && mode==CompanionMode.TAMAGOTCHI && !sleeping
    private fun updateProximityRegistration() {
        val sensor=sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        val shouldRegister=resumed && mode==CompanionMode.TAMAGOTCHI && !sleeping && sensor!=null
        if(shouldRegister && sensor!=null && !proximityRegistered) {
            proximityRegistered=sensorManager.registerListener(sensorListener,sensor,SensorManager.SENSOR_DELAY_NORMAL)
        } else if(!shouldRegister && proximityRegistered) {
            sensor?.let { sensorManager.unregisterListener(sensorListener,it) }
            proximityRegistered=false
            proximityNear=false
            proximityGate.endNear()
            handler.removeCallbacks(proximityReaction)
        }
    }
    private fun setMode(next:CompanionMode) {
        if(mode==next) return
        mode=next
        prefs.edit().putString("companionMode",next.name).apply()
        updateProximityRegistration()
        clearDirectListen()
        replyWatchdog?.let(handler::removeCallbacks); replyWatchdog=null
        activeReplyUtterance=null
        tts?.stop(); speaking=false
        if(next==CompanionMode.TAMAGOTCHI) {
            tts?.shutdown(); tts=null; ttsReady=false
            if(busy && !loadingModel) { cancelled=true; runCatching { LocalBrainRuntime.brain.cancel() } }
            voiceEnabled=false; listening=false
            VoiceForegroundService.send(this,VoiceForegroundService.ACTION_STOP)
            ready=false
            worker.execute { LocalBrainRuntime.close() }
            status.text=if(sleeping) "Dormindo" else "Tamagotchi · toque para brincar"
            if(!sleeping) playCompanionTone()
        } else {
            voiceEnabled=true
            if(tts==null) initTts()
            status.text=if(sleeping) "Dormindo" else "Modo IA · diga Ei, ${prefs.getString("name","Nilo")}"
            if(!sleeping && prefs.getBoolean("llmEnabled",true) && modelFile.isFile && !ready && !loadingModel) loadSavedModel()
            if(!sleeping) scheduleListen(300)
        }
        refreshModeUi()
    }
    private fun loadSavedModel() {
        if(loadingModel || !modelFile.isFile) return
        busy=true; loadingModel=true; allowVoiceWhileLoading=true; status.text="Carregando modelo local..."
        worker.execute {
            try {
                LocalBrainRuntime.load(modelFile)
                ui {
                    busy=false; loadingModel=false; allowVoiceWhileLoading=false; ready=mode==CompanionMode.IA && prefs.getBoolean("llmEnabled",true)
                    if(!ready) {
                        status.text=if(mode==CompanionMode.TAMAGOTCHI) "Tamagotchi · toque para brincar" else "Modo IA · respostas programadas"
                        worker.execute { LocalBrainRuntime.close() }
                        return@ui
                    }
                    val pending=pendingQuestion; pendingQuestion=null
                    if(pending!=null) ask(pending) else {
                        status.text=if(listening) "Escutando — diga Ei, "+prefs.getString("name","Nilo") else "Modelo pronto · iniciando escuta"
                        scheduleListen(500)
                    }
                }
            } catch(t:Throwable) {
                ui {
                    busy=false; loadingModel=false; allowVoiceWhileLoading=false; ready=false; pendingQuestion=null
                    status.text="Falha ao carregar o cérebro: "+(t.message ?: t.javaClass.simpleName)
                    scheduleListen()
                }
            }
        }
    }
    private fun askDialog() {
        if(busy) return
        val input=EditText(this).apply { hint="Converse com o robô"; setSingleLine(false) }
        AlertDialog.Builder(this).setTitle("Mensagem").setView(input)
            .setNegativeButton("Cancelar",null).setPositiveButton("Enviar"){_,_->ask(input.text.toString())}.show()
    }
    private fun ask(question:String) {
        val q=question.trim()
        if(q.isEmpty() || (busy && !(loadingModel && allowVoiceWhileLoading))) return
        if(mode==CompanionMode.TAMAGOTCHI) { playCompanionTone(); status.text="Tamagotchi · toque para brincar"; return }
        if(companion.ignores(SystemClock.uptimeMillis())) {
            if(Behavior.isInsult(q)) { companion.insult(SystemClock.uptimeMillis()); persistDailyMood() }
            status.text="Ainda tô bravo · volto já"; return
        }
        MemoryLearning.extractCatchphrase(q)?.let { phrase ->
            companion.conversation(SystemClock.uptimeMillis()); persistDailyMood()
            val acknowledgement="Combinado! Quando você disser ‘${phrase.trigger}’, eu respondo ‘${phrase.reply}’."
            localMemory.remember(q,acknowledgement)
            setResponse(acknowledgement); status.text="Bordão aprendido · guardado neste aparelho"
            face.expression=Expression.HAPPY; speak(acknowledgement); return
        }
        localMemory.learnedCatchphraseReply(q)?.let { learnedReply ->
            companion.conversation(SystemClock.uptimeMillis()); persistDailyMood()
            localMemory.remember(q,learnedReply)
            setResponse(learnedReply); status.text="Bordão aprendido · resposta instantânea"
            face.expression=Expression.HAPPY; speak(learnedReply); return
        }
        if(Behavior.isInsult(q)) {
            companion.insult(SystemClock.uptimeMillis()); face.expression=Expression.ANGRY
            persistDailyMood()
            showTransientReaction("Isso foi rude. Vou ficar bravo por uns 10 segundos.")
            status.text="Bravo · respiro e já volto"
            speak(response.text.toString()); return
        }
        localMemory.learnedFactReply(q)?.let { rememberedAnswer ->
            companion.conversation(SystemClock.uptimeMillis()); persistDailyMood()
            localMemory.remember(q,rememberedAnswer)
            setResponse(rememberedAnswer); status.text="Lembrei de você · memória local"
            face.expression=Expression.HAPPY; speak(rememberedAnswer); return
        }
        localMemory.recalledStoryReply(q)?.let { rememberedStory ->
            companion.conversation(SystemClock.uptimeMillis()); persistDailyMood()
            localMemory.remember(q, rememberedStory)
            setResponse(rememberedStory); status.text="Achei uma lembrança no diário local"
            face.expression=Expression.HAPPY; speak(rememberedStory); return
        }
        Behavior.quickReply(q)?.let { quickAnswer ->
            companion.conversation(SystemClock.uptimeMillis()); persistDailyMood()
            localMemory.remember(q, quickAnswer)
            setResponse(quickAnswer); status.text="Resposta rápida offline · sem esperar o GGUF"
            face.expression=Expression.HAPPY; speak(quickAnswer); return
        }
        if(!prefs.getBoolean("llmEnabled",true)) {
            val answer=Behavior.scriptedReply(q)
            companion.conversation(SystemClock.uptimeMillis()); persistDailyMood()
            localMemory.remember(q,answer)
            setResponse(answer); status.text="Resposta programada · LLM desligada"
            face.expression=Expression.HAPPY; speak(answer); return
        }
        if(loadingModel && allowVoiceWhileLoading && modelFile.isFile) {
            pendingQuestion=q
            setResponse("Guardei seu pedido. Assim que meu cérebro terminar de carregar, eu respondo.")
            face.expression=Expression.THINKING
            status.text="Pedido guardado · respondo quando o GGUF terminar de carregar"
            return
        }
        if(!ready) {
            if(modelFile.isFile && !loadingModel) loadSavedModel()
            val answer=Behavior.scriptedReply(q)
            companion.conversation(SystemClock.uptimeMillis()); persistDailyMood()
            localMemory.remember(q,answer)
            setResponse(answer)
            status.text=when {
                modelFile.isFile -> "Resposta rápida offline · GGUF carrega ao fundo"
                else -> "Resposta programada offline · GGUF opcional"
            }
            face.expression=Expression.HAPPY; speak(answer); return
        }
        val b=LocalBrainRuntime.brain
        companion.conversation(SystemClock.uptimeMillis()); persistDailyMood()
        if(cameraEnabled) { resumeCameraAfterInference=true; stopCamera() }
        tts?.stop(); speaking=false
        if(voiceEnabled) listen()
        busy=true; cancelled=false; lastTouch=SystemClock.uptimeMillis()
        face.expression=Expression.THINKING; setResponse(""); status.text="Pensando localmente..."
        val threads=2
        val history=localMemory.contextFor(q)
        val prompt=Behavior.prompt(prefs.getString("name","Nilo").orEmpty(),prefs.getString("style","papagaio brincalhão, piadas curtas e bordões de vez em quando").orEmpty(),prefs.getString("memory","").orEmpty(),history,q,prefs.getBoolean("thinkingPrefix",true),companion.dailyView().personalityHint)
        b.resetCancel()
        worker.execute {
            try {
                val result=b.generate(prompt,threads) { part ->
                    ui { if(!cancelled) { setResponse(part); face.expression=Expression.THINKING } }
                }
                val answer=result.text.substringAfterLast("</think>").trim()
                if(answer.isNotBlank() && !cancelled) localMemory.remember(q,answer)
                ui {
                    busy=false
                    val rate=if(result.totalMs>result.firstMs && result.firstMs>=0)
                        ((result.tokens-1).coerceAtLeast(0)*1000.0/(result.totalMs-result.firstMs)) else 0.0
                    lastMetrics=String.format(Locale.US,"Tokens: %d | TTFT: %d ms | Total: %d ms | %.2f t/s",result.tokens,result.firstMs,result.totalMs,rate)
                    resumeCameraIfNeeded()
                    if(cancelled) { status.text="Interrompido"; face.expression=Expression.NORMAL; scheduleListen() }
                    else {
                        setResponse(answer)
                        status.text=lastMetrics; face.expression=Expression.HAPPY
                        if(answer.isNotBlank()) speak(answer) else scheduleListen()
                    }
                }
            } catch(t:Throwable) { ui { busy=false; resumeCameraIfNeeded(); status.text="Erro: "+t.message; face.expression=Expression.SAD; scheduleListen() } }
        }
    }
    private fun stopCurrent() {
        cancelled=true
        if(busy) LocalBrainRuntime.brain.cancel()
        voiceEnabled=false
        handler.removeCallbacks(listenAgain)
        clearDirectListen()
        VoiceForegroundService.send(this,VoiceForegroundService.ACTION_STOP)
        replyWatchdog?.let(handler::removeCallbacks); replyWatchdog=null
        activeReplyUtterance=null
        listening=false; tts?.stop(); speaking=false
        face.expression=Expression.NORMAL
        status.text=if(busy) "Interrompendo..." else "Escuta pausada"
    }
    private fun scheduleDirectListenTimeout() {
        directListenWindow.start(SystemClock.uptimeMillis())
        handler.removeCallbacks(directListenTimeout)
        handler.postDelayed(directListenTimeout,directListenWindow.remainingMs(SystemClock.uptimeMillis()))
    }
    private fun clearDirectListen() {
        directListenWindow.close()
        handler.removeCallbacks(directListenTimeout)
    }
    private fun restoreVoiceStandbyStatus() {
        if(!::status.isInitialized) return
        val now=SystemClock.uptimeMillis()
        status.text=VoiceStandbyStatus.text(
            prefs.getString("name","Nilo").orEmpty(), mode, sleeping, voiceEnabled, listening,
            directListenWindow.isOpen(now), directListenWindow.remainingMs(now),
            prefs.getBoolean(VoiceForegroundService.KEY_MICROPHONE_SILENCED,false)
        )
    }
    private fun showTemporaryVoiceStatus(message:String, durationMs:Long=1_800L) {
        val generation=++temporaryStatusGeneration
        status.text=message
        handler.postDelayed({
            if(generation==temporaryStatusGeneration && resumed && !busy && !speaking) restoreVoiceStandbyStatus()
        },durationMs)
    }
    private fun listen() {
        if(mode!=CompanionMode.IA || !voiceEnabled || !resumed || dead || (busy && !allowVoiceWhileLoading) || listening || speaking || sleeping || shouldSleepNow(SystemClock.uptimeMillis())) return
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED) { microphonePermission.launch(Manifest.permission.RECORD_AUDIO); return }
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        status.text="Iniciando escuta local contínua…"
        VoiceForegroundService.send(this,VoiceForegroundService.ACTION_START)
    }
    private fun processRecognizedSpeech(transcript:String) {
        val direct=directListenWindow.isOpen(SystemClock.uptimeMillis())
        val command=Behavior.commandForListening(transcript,prefs.getString("name","Nilo").orEmpty(),direct)
        if(direct && command!=null) clearDirectListen()
        if(command==null) {
            listening=true
            showTemporaryVoiceStatus(
                if(allowVoiceWhileLoading) "Frase sem chamada · cérebro carregando" else "Frase sem chamada · continue com Ei, Nilo"
            )
        } else if(command.isBlank()) {
            directListenWindow.arm()
            scheduleDirectListenTimeout()
            voiceRetryDelay=500L
            showTransientReaction("Tô aqui. Manda a boa.")
            face.expression=Expression.LISTENING
            status.text="Pode falar em até 15 segundos"
            // Keep Vosk open: TTS here suppresses the command if the user says it after the wake word.
            playCompanionTone()
        } else { voiceRetryDelay=500L; ask(command) }
    }
    private fun scheduleListen(delay:Long=voiceRetryDelay) {
        if(!voiceEnabled || !resumed || dead) return
        handler.removeCallbacks(listenAgain)
        handler.postDelayed(listenAgain,delay.coerceIn(300L,10000L))
    }
    private fun initTts() {
        tts=TextToSpeech(this) { result ->
            if(result!=TextToSpeech.SUCCESS || dead) return@TextToSpeech
            val engine=tts ?: return@TextToSpeech
            val voice=engine.voices?.filter { !it.isNetworkConnectionRequired && it.locale.language=="pt" && !it.features.orEmpty().contains("notInstalled") }
                ?.sortedByDescending { it.locale.country=="BR" }?.firstOrNull()
            ttsReady=voice!=null && engine.setVoice(voice)==TextToSpeech.SUCCESS
            engine.setOnUtteranceProgressListener(object:UtteranceProgressListener(){
                override fun onStart(id:String?) {
                    if(id!=activeReplyUtterance) return
                    ui { if(id==activeReplyUtterance) { speaking=true; face.expression=Expression.SPEAKING } }
                }
                override fun onDone(id:String?) = finishReplyUtterance(id)
                @Deprecated("Deprecated in Java") override fun onError(id:String?) = finishReplyUtterance(id)
                override fun onStop(id:String?,interrupted:Boolean) = finishReplyUtterance(id)
            })
        }
    }
    private fun finishReplyUtterance(id:String?) {
        if(id==null || id!=activeReplyUtterance) return
        ui {
            if(id!=activeReplyUtterance) return@ui
            replyWatchdog?.let(handler::removeCallbacks)
            replyWatchdog=null
            activeReplyUtterance=null
            speaking=false
            face.expression=Expression.NORMAL
            acceptVoiceResults()
            restoreVoiceStandbyStatus()
            scheduleListen(300)
        }
    }
    private fun speak(text:String) {
        handler.removeCallbacks(listenAgain)
        if(mode==CompanionMode.TAMAGOTCHI) { playCompanionTone(); return }
        if(!ttsReady) {
            status.text="Resposta em texto · voz local não instalada"
            scheduleListen(300)
            handler.postDelayed({ if(resumed && !busy && !speaking) restoreVoiceStandbyStatus() },2_000L)
            return
        }
        pauseVoiceForResponse()
        val utteranceId="reply-${++replySequence}"
        activeReplyUtterance=utteranceId
        speaking=true
        replyWatchdog?.let(handler::removeCallbacks)
        val watchdog=Runnable {
            if(activeReplyUtterance==utteranceId) {
                tts?.stop()
                finishReplyUtterance(utteranceId)
            }
        }
        replyWatchdog=watchdog
        handler.postDelayed(watchdog,(4_000L+text.length*90L).coerceIn(8_000L,30_000L))
        if(tts?.speak(text,TextToSpeech.QUEUE_FLUSH,null,utteranceId)!=TextToSpeech.SUCCESS) finishReplyUtterance(utteranceId)
    }
    private fun pauseVoiceForResponse() {
        // Keep AudioRecord and Vosk alive while speaking; discard recognized results
        // to avoid hearing the robot's own TTS without restarting the microphone.
        VoiceForegroundService.send(this,VoiceForegroundService.ACTION_SUPPRESS_RESULTS)
        listening=true
    }
    private fun acceptVoiceResults() {
        if(voiceEnabled && !sleeping) {
            VoiceForegroundService.send(this,VoiceForegroundService.ACTION_ACCEPT_RESULTS)
            listening=true
        }
    }
    private fun toggleCamera() {
        if(busy) return
        if(sleeping) { status.text="Dormindo · câmera pausada"; return }
        if(cameraEnabled) { stopCamera(); status.text="Câmera desligada"; return }
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED) cameraPermission.launch(Manifest.permission.CAMERA)
        else startCamera()
    }
    private fun startCamera(updateStatus:Boolean=true) {
        if(sleeping) { resumeCameraAfterSleep=true; return }
        if(cameraEnabled) return
        cameraEnabled=true
        val epoch=++cameraEpoch
        val future=ProcessCameraProvider.getInstance(this)
        future.addListener({
            if(dead || !cameraEnabled || epoch!=cameraEpoch) return@addListener
            try {
                cameraProvider=future.get()
                val localDetector=FaceDetection.getClient(FaceDetectorOptions.Builder()
                    .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST).build())
                detector=localDetector
                val analysis=ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setTargetResolution(android.util.Size(320,240)).build()
                var lastFrame=0L
                analysis.setAnalyzer(cameraWorker) { proxy ->
                    val now=SystemClock.uptimeMillis()
                    if(now-lastFrame<350) { proxy.close(); return@setAnalyzer }
                    lastFrame=now
                    analyzeFace(proxy,localDetector,epoch)
                }
                cameraProvider?.bindToLifecycle(this,CameraSelector.DEFAULT_FRONT_CAMERA,analysis)
                if(updateStatus) status.text="Câmera local ligada"
            } catch(t:Throwable) { stopCamera(); status.text="Câmera indisponível: "+t.message }
        },ContextCompat.getMainExecutor(this))
    }
    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    private fun analyzeFace(proxy:ImageProxy, localDetector:FaceDetector, epoch:Int) {
        val media=proxy.image
        if(media==null) { proxy.close(); return }
        val rotation=proxy.imageInfo.rotationDegrees
        val w=if(rotation%180==0) proxy.width else proxy.height
        val h=if(rotation%180==0) proxy.height else proxy.width
        try {
            localDetector.process(InputImage.fromMediaImage(media,rotation))
                .addOnSuccessListener { faces ->
                    val found=faces.maxByOrNull { it.boundingBox.width()*it.boundingBox.height() }
                    if(found!=null) ui {
                        if(cameraEnabled && !sleeping && epoch==cameraEpoch) {
                            lastFace=SystemClock.uptimeMillis()
                            face.gazeX=(1f-2f*found.boundingBox.exactCenterX()/w).coerceIn(-1f,1f)
                            face.gazeY=(2f*found.boundingBox.exactCenterY()/h-1f).coerceIn(-1f,1f)
                        }
                    }
                }.addOnCompleteListener { proxy.close() }
        } catch(_:Throwable) { proxy.close() }
    }
    private fun stopCamera() {
        cameraEnabled=false; cameraEpoch++; lastFace=0L
        cameraProvider?.unbindAll(); detector?.close(); detector=null
        face.gazeX=0f; face.gazeY=0f
    }
    private fun resumeCameraIfNeeded() {
        if(!resumeCameraAfterInference) return
        resumeCameraAfterInference=false
        if(sleeping) { resumeCameraAfterSleep=true; return }
        if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED) startCamera(updateStatus=false)
    }
    private fun shouldSleepNow(now:Long):Boolean {
        val hour=LocalTime.now().hour
        val nighttime=hour>=22 || hour<6
        if(!nighttime) return false
        if(hasLightSensor && lightLux>=20f) return false
        return now>=awakeOverrideUntil
    }
    private fun setSleeping(value:Boolean) {
        sleeping=value
        prefs.edit().putBoolean("sleeping",value).apply()
        updateProximityRegistration()
        if(value) {
            handler.removeCallbacks(listenAgain)
            VoiceForegroundService.send(this,VoiceForegroundService.ACTION_SLEEP)
            listening=false
            if(speaking) {
                replyWatchdog?.let(handler::removeCallbacks); replyWatchdog=null
                activeReplyUtterance=null
                tts?.stop(); speaking=false
            }
            if(cameraEnabled) { resumeCameraAfterSleep=true; stopCamera() }
            face.gazeX=0f; face.gazeY=0f
            face.expression=Expression.SLEEP
            setResponse("Zzz... acenda a luz ou me dê um chacoalhão.")
            status.text="Dormindo"
        } else {
            companion.wakeHappy(SystemClock.uptimeMillis()); persistDailyMood()
            VoiceForegroundService.send(this,VoiceForegroundService.ACTION_WAKE)
            if(mode==CompanionMode.IA && prefs.getBoolean("llmEnabled",true) && modelFile.isFile && !ready && !loadingModel) loadSavedModel()
            face.expression=Expression.SURPRISED
            showTransientReaction("Acordei! Qual é a boa?")
            status.text="Acordei · pronto pra bagunça"
            if(resumeCameraAfterSleep) { resumeCameraAfterSleep=false; if(checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED) startCamera(updateStatus=false) }
            if(voiceEnabled) scheduleListen(300)
        }
    }
    private fun wakeFromSensor(message:String) {
        awakeOverrideUntil=SystemClock.uptimeMillis()+300_000L
        if(sleeping) setSleeping(false) else companion.wake(SystemClock.uptimeMillis())
        persistDailyMood()
        showTransientReaction(message)
        status.text="Acordado pelo sensor"
        if(voiceEnabled) scheduleListen(300)
    }
    private fun persistDailyMood(now:Long=System.currentTimeMillis()) {
        val snapshot=companion.snapshot(now)
        prefs.edit().putInt("dailyMood",snapshot.score).putInt("dailyAnnoyances",snapshot.annoyances)
            .putLong("dailyMoodUpdatedAt",snapshot.updatedAt)
            .putString("dailyMoodEvents",snapshot.eventLedger)
            .putLong("dailyLastConversationAt",snapshot.lastConversationAt).apply()
        lastMoodSaveAt=now
    }
    private fun updateMess() {
        if(sleeping || hasMess || System.currentTimeMillis()<nextMessAt) return
        hasMess=true; face.hasMess=true; prefs.edit().putBoolean("hasMess",true).apply()
        if(!busy) { setResponse("Ops... deixei um presentinho. Toca nele pra limpar!"); status.text="Tamagotchi: sujeira pendente" }
    }
    private fun cleanMess() {
        if(!hasMess) return
        hasMess=false; face.hasMess=false
        nextMessAt=System.currentTimeMillis()+MESS_INTERVAL_MS
        prefs.edit().putBoolean("hasMess",false).putInt("messCadenceVersion",MESS_CADENCE_VERSION).putLong("nextMessAt",nextMessAt).apply()
        companion.affection(SystemClock.uptimeMillis()); persistDailyMood()
        showTransientReaction("Valeu! Agora tô limpinho.")
        status.text="Tamagotchi: tudo limpo"
        speak(response.text.toString())
    }
    private fun reactToSlip(direction:Float) {
        face.slip(direction)
        showTransientReaction("Uiii! Escorreguei pro lado!")
        status.text="Uiii! Senti o celular virar."
        if(ttsReady && !speaking) speak("Uiii!") else playSlipSqueak()
    }
    private fun playSlipSqueak() {
        runCatching {
            val tone=slipTone ?: ToneGenerator(AudioManager.STREAM_MUSIC,65).also { slipTone=it }
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2,160)
        }
    }
    private fun playCompanionTone() {
        runCatching {
            val tone=slipTone ?: ToneGenerator(AudioManager.STREAM_MUSIC,55).also { slipTone=it }
            val angry=companion.view(SystemClock.uptimeMillis(),sleeping).feeling==Feeling.ANGRY
            tone.startTone(if(angry) ToneGenerator.TONE_PROP_BEEP2 else ToneGenerator.TONE_PROP_ACK,180)
        }
    }
    private fun showMoodDetails() {
        val short=companion.view(SystemClock.uptimeMillis(),sleeping)
        val daily=companion.dailyView(System.currentTimeMillis())
        val details="Emoção agora: ${short.feeling.label} · ${short.intensity}%\n"+
            "Humor das últimas 24 horas: ${daily.label} · ${daily.score}%\n"+
            "Incômodos recentes: ${daily.annoyances}\n"+
            "Estado: ${if(sleeping) "dormindo" else "acordado"}\n"+
            "Escuta: ${if(voiceEnabled && listening) "ativa" else "pausada"}\n"+
            "Sensor de proximidade: ${if(sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)!=null) "disponível" else "indisponível"}\n"+
            "Gesto por proximidade: ${if(mode==CompanionMode.TAMAGOTCHI && proximityRegistered) "ativo" else "inativo fora do Tamagotchi/sono"}"
        AlertDialog.Builder(this).setTitle("Humor do Nilo").setMessage(details)
            .setPositiveButton("Fechar",null).show()
    }
    private fun settings() {
        if(busy) return
        val layout=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(20),0,dp(20),0) }
        val name=EditText(this).apply { hint="Nome do robô"; setText(prefs.getString("name","Nilo")) }
        val memory=EditText(this).apply { hint="Memória declarada (nome, preferências)"; setText(prefs.getString("memory","")); maxLines=3 }
        val style=EditText(this).apply { hint="Manias, bordões e jeito de brincar"; setText(prefs.getString("style","papagaio brincalhão, piadas curtas e bordões de vez em quando")); maxLines=3 }
        val prefix=CheckBox(this).apply { text="Desativar pensamento Qwen3/3.5"; isChecked=prefs.getBoolean("thinkingPrefix",true) }
        val llm=CheckBox(this).apply { text="Usar LLM local no modo IA"; isChecked=prefs.getBoolean("llmEnabled",true) }
        layout.addView(name);layout.addView(style);layout.addView(memory)
        layout.addView(TextView(this).apply { text="Conversas, fatos e bordões que eu aprender ficam só neste aparelho. Apagar o histórico também apaga esses aprendizados."; setPadding(0,dp(8),0,dp(8)) })
        layout.addView(Button(this).apply {
            text="Ver o que aprendi"; isAllCaps=false
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity).setTitle("Memória local do Nilo")
                    .setMessage(localMemory.learnedSummary()).setPositiveButton("Fechar",null).show()
            }
        })
        layout.addView(Button(this).apply {
            text="Apagar histórico de conversas"; isAllCaps=false
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity).setMessage("Apagar todas as conversas salvas neste aparelho?")
                    .setNegativeButton("Cancelar",null).setPositiveButton("Apagar") { _,_ ->
                        localMemory.clearAll()
                        Toast.makeText(this@MainActivity,"Histórico apagado",Toast.LENGTH_SHORT).show()
                    }.show()
            }
        })
        layout.addView(TextView(this).apply { text="CPU: 2 threads para resposta e 4 no prompt"; setPadding(0,dp(6),0,dp(6)) });layout.addView(llm);layout.addView(prefix)
        val settingsScroll=ScrollView(this).apply { addView(layout) }
        AlertDialog.Builder(this).setTitle("Configuração local").setView(settingsScroll)
            .setNegativeButton("Cancelar",null).setNeutralButton("Limpar memória"){_,_->prefs.edit().remove("memory").apply()}
            .setPositiveButton("Salvar"){_,_->
                prefs.edit().putString("name",name.text.toString().take(32)).putString("style",style.text.toString().take(180))
                    .putString("memory",memory.text.toString().take(160)).putBoolean("thinkingPrefix",prefix.isChecked)
                    .putBoolean("llmEnabled",llm.isChecked).apply()
                if(!llm.isChecked) { ready=false; worker.execute { LocalBrainRuntime.close() } }
                else if(mode==CompanionMode.IA && modelFile.isFile && !ready && !loadingModel) loadSavedModel()
            }.show()
    }
    private fun diagnostics() {
        val info=ActivityManager.MemoryInfo()
        (getSystemService(ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        val battery=registerReceiver(null,android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val temp=(battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,0) ?: 0)/10.0
        val thermal=if(Build.VERSION.SDK_INT>=29) (getSystemService(POWER_SERVICE) as PowerManager).currentThermalStatus.toString() else "n/d"
        val voiceMode="Vosk contínuo · serviço de microfone em primeiro plano"
        val audioManager=getSystemService(AUDIO_SERVICE) as AudioManager
        val androidRecordings=runCatching { audioManager.activeRecordingConfigurations }.getOrNull()
        val recordingState=when {
            androidRecordings==null -> "indisponível"
            androidRecordings.isEmpty() -> "nenhuma sessão ativa"
            else -> androidRecordings.joinToString { config ->
                val source=when(config.clientAudioSource) {
                    MediaRecorder.AudioSource.VOICE_RECOGNITION -> "reconhecimento de voz"
                    MediaRecorder.AudioSource.MIC -> "microfone"
                    else -> "fonte ${config.clientAudioSource}"
                }
                val silence=if(Build.VERSION.SDK_INT>=29 && config.isClientSilenced) " · silenciada pelo Android" else ""
                source+silence
            }
        }
        val now=SystemClock.elapsedRealtime()
        fun elapsedSince(at:Long)=if(at<=0L) "nunca" else "há "+((now-at).coerceAtLeast(0L)/1000)+" s"
        val audioHeartbeatAt=AudioCaptureDiagnostics.lastReadAtWallMs
        val audioLevel=AudioCaptureDiagnostics.levelPercent
        val recentAudioPeak=AudioCaptureDiagnostics.recentPeakPercent()
        val audioHeartbeat=if(audioHeartbeatAt<=0L) "nunca" else String.format(Locale.US,"há %d s · nível %.2f%% · pico nos últimos 5 s %.2f%%",((System.currentTimeMillis()-audioHeartbeatAt).coerceAtLeast(0L)/1000),audioLevel,recentAudioPeak)
        val details="ABI: "+Build.SUPPORTED_ABIS.joinToString()+ "\nRAM disponível: "+info.availMem/1048576+" MB\nRAM total: "+info.totalMem/1048576+" MB\nModelo: "+modelFile.length()/1048576+" MB\nVoz: "+voiceMode+"\nModelo de voz pronto: "+prefs.getBoolean("voiceModelLoaded",false)+"\nCaptura do serviço: "+prefs.getBoolean("voiceCapturing",false)+"\nMicrofone silenciado: "+prefs.getBoolean(VoiceForegroundService.KEY_MICROPHONE_SILENCED,false)+"\nGravações vistas pelo Android: "+recordingState+"\nAGC do microfone: "+AudioCaptureDiagnostics.automaticGainControlStatus+"\nGanho digital: "+AudioCaptureDiagnostics.softwareGainStatus+" · atual "+String.format(java.util.Locale.ROOT,"%.1f×",AudioCaptureDiagnostics.softwareGainFactor)+" · pico em 5 s "+String.format(java.util.Locale.ROOT,"%.1f×",AudioCaptureDiagnostics.recentSoftwareGainPeak())+"\nÚltima leitura do microfone: "+audioHeartbeat+"\nÚltima hipótese parcial: "+lastVoicePartial+" ("+elapsedSince(lastVoicePartialAt)+")\nÚltima frase completa: "+lastVoiceFinal+" ("+elapsedSince(lastVoiceFinalAt)+")\nTemperatura bateria: "+temp+" °C\nEstado térmico Android: "+thermal+"\nVoz TTS local: "+ttsReady+"\n"+lastMetrics
        AlertDialog.Builder(this).setTitle("Diagnóstico").setMessage(details)
            .setNeutralButton("Benchmark"){_,_->ask("Diga em duas frases o que é um robô de companhia.")}.setPositiveButton("Fechar",null).show()
    }
    override fun onResume() {
        super.onResume(); resumed=true
        val sleepingBeforeResume=sleeping
        sleeping=prefs.getBoolean("sleeping",sleeping)
        companionState=loadCompanionState()
        if(sleepingBeforeResume && !sleeping) {
            awakeOverrideUntil=SystemClock.uptimeMillis()+300_000L
            companion.wakeHappy(SystemClock.uptimeMillis()); persistDailyMood()
        }
        prefs.edit().putBoolean(VoiceForegroundService.KEY_APP_VISIBLE,true).apply()
        if(!voiceReceiverRegistered) {
            val filter=android.content.IntentFilter().apply {
                addAction(VoiceForegroundService.ACTION_READY); addAction(VoiceForegroundService.ACTION_TEXT); addAction(VoiceForegroundService.ACTION_PARTIAL)
                addAction(VoiceForegroundService.ACTION_ERROR); addAction(VoiceForegroundService.ACTION_STOPPED)
                addAction(VoiceForegroundService.ACTION_MICROPHONE_STATE)
                addAction(VoiceForegroundService.ACTION_BACKGROUND_ANSWER)
                addAction(VoiceForegroundService.ACTION_SENSOR_WAKE)
            }
            ContextCompat.registerReceiver(this,voiceReceiver,filter,ContextCompat.RECEIVER_NOT_EXPORTED)
            voiceReceiverRegistered=true
        }
        sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)?.let { sensorManager.registerListener(sensorListener,it,SensorManager.SENSOR_DELAY_NORMAL) }
        sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let { sensorManager.registerListener(sensorListener,it,SensorManager.SENSOR_DELAY_NORMAL) }
        val shouldSleep=shouldSleepNow(SystemClock.uptimeMillis())
        if(shouldSleep!=sleeping) setSleeping(shouldSleep)
        else if(sleeping) VoiceForegroundService.send(this,VoiceForegroundService.ACTION_SLEEP)
        updateProximityRegistration()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
        val answer=prefs.getString(VoiceForegroundService.KEY_PENDING_ANSWER,null)
        if(answer!=null) {
            setResponse(answer)
            status.text="Resposta local · Nilo respondeu enquanto você não estava aqui"
            face.expression=Expression.HAPPY
            prefs.edit().remove(VoiceForegroundService.KEY_PENDING_ANSWER).apply()
        }
        val pending=prefs.getString(VoiceForegroundService.KEY_PENDING_COMMAND,null)
        if(pending!=null && !prefs.getBoolean(VoiceForegroundService.KEY_INFERENCE_BUSY,false)) {
            prefs.edit().remove(VoiceForegroundService.KEY_PENDING_COMMAND).apply()
            processRecognizedSpeech(prefs.getString("name","Nilo").orEmpty()+" "+pending)
        }
        if(voiceEnabled) scheduleListen(500)
    }
    override fun onDestroy() {
        dead=true; voiceEnabled=false; handler.removeCallbacksAndMessages(null); stopCamera()
        sensorManager.unregisterListener(sensorListener)
        proximityRegistered=false; proximityNear=false; proximityGate.endNear()
        if(voiceReceiverRegistered) { unregisterReceiver(voiceReceiver); voiceReceiverRegistered=false }
        activeReplyUtterance=null; replyWatchdog=null
        tts?.stop(); tts?.shutdown()
        slipTone?.release(); slipTone=null
        cameraWorker.shutdown(); localMemory.close()
        super.onDestroy()
    }
    override fun onPause() {
        resumed=false; sensorManager.unregisterListener(sensorListener)
        proximityRegistered=false; proximityNear=false; proximityGate.endNear(); handler.removeCallbacks(proximityReaction)
        handler.removeCallbacks(ticker)
        prefs.edit().putBoolean(VoiceForegroundService.KEY_APP_VISIBLE,false).apply()
        listening=false
        if(voiceReceiverRegistered) { unregisterReceiver(voiceReceiver); voiceReceiverRegistered=false }
        super.onPause()
        handler.removeCallbacks(listenAgain)
        if(speaking) {
            replyWatchdog?.let(handler::removeCallbacks); replyWatchdog=null
            activeReplyUtterance=null
            tts?.stop(); speaking=false; acceptVoiceResults()
        }
    }
}



