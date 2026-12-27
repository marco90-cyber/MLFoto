package com.marco90.mlfoto.backup

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.MediaStore
import android.text.format.Formatter
import android.util.Log
import com.marco90.mlfoto.MainActivity
import com.marco90.mlfoto.R
import com.marco90.mlfoto.data.Server
import java.time.LocalDate

/**
 * Backup automatico con il JobScheduler di Android:
 * un lavoro parte quando compaiono foto o video nuovi, uno ogni 30 minuti riprova quello rimasto indietro.
 */
class BackupJob : JobService() {

    override fun onStartJob(params: JobParameters): Boolean {
        if (!Backup.config.value.auto || !Server.config.value.ready) {
            cancel(this)
            return false
        }
        Backup.start(manual = false) {
            Handler(Looper.getMainLooper()).post {
                jobFinished(params, false)
                // Il lavoro "foto nuove" vale una volta sola: si rimette in attesa
                if (params.jobId == CONTENT) watch(applicationContext)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        // Tempo scaduto: senza limiti di batteria il servizio tiene viva la copia, altrimenti riprende dopo
        if (!getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) Backup.cancel()
        return true
    }

    companion object {
        private const val CONTENT = 7001
        private const val PERIODIC = 7002

        private fun scheduler(ctx: Context) = ctx.getSystemService(JobScheduler::class.java)

        private fun builder(ctx: Context, id: Int) = JobInfo.Builder(id, ComponentName(ctx, BackupJob::class.java))

        /** Accende o spegne il backup automatico secondo le impostazioni. */
        fun apply(ctx: Context) {
            if (!Backup.config.value.auto || !Server.config.value.ready) {
                cancel(ctx)
                return
            }
            val s = scheduler(ctx)
            try {
                // Riprogrammare un lavoro in corso lo fermerebbe: solo se manca
                if (s.getPendingJob(PERIODIC) == null) s.schedule(
                    builder(ctx, PERIODIC).setPeriodic(30 * 60 * 1000L).setPersisted(true).build()
                )
                if (s.getPendingJob(CONTENT) == null) watch(ctx)
            } catch (e: Exception) {
                Log.w("MLFoto", "Backup automatico non programmato", e)
            }
        }

        private fun watch(ctx: Context) {
            if (!Backup.config.value.auto) return
            try {
                val job = builder(ctx, CONTENT)
                listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.Video.Media.EXTERNAL_CONTENT_URI).forEach {
                    job.addTriggerContentUri(JobInfo.TriggerContentUri(it, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
                }
                job.setTriggerContentUpdateDelay(10_000).setTriggerContentMaxDelay(60_000)
                scheduler(ctx).schedule(job.build())
            } catch (e: Exception) {
                Log.w("MLFoto", "Avviso per le foto nuove non attivo: ${e.message}")
            }
        }

        fun cancel(ctx: Context) {
            scheduler(ctx).cancel(CONTENT)
            scheduler(ctx).cancel(PERIODIC)
        }
    }
}

private fun openApp(ctx: Context) =
    PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

/** Tiene viva la copia anche a schermo spento e mostra l'avanzamento in notifica. */
class BackupService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    private val ticker = object : Runnable {
        override fun run() {
            if (!Backup.running.value) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return
            }
            getSystemService(NotificationManager::class.java).notify(ID, build())
            handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Backup in corso", NotificationManager.IMPORTANCE_LOW))
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MLFoto:backup").apply { acquire() }
        @Suppress("DEPRECATION")
        wifiLock = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager)
            .createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "MLFoto:backup").apply { acquire() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT >= 34) startForeground(ID, build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(ID, build())
        if (intent?.action == CANCEL) Backup.cancel()
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, 500)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (_: Exception) { }
        try { wifiLock?.release() } catch (_: Exception) { }
        super.onDestroy()
    }

    private fun build(): Notification {
        val p = Backup.progress.value
        val text = if (p == null) "Preparazione…" else
            "${p.files + 1} di ${p.totalFiles} · ${Formatter.formatFileSize(this, p.bytes)} di ${Formatter.formatFileSize(this, p.totalBytes)}"
        val cancel = PendingIntent.getService(this, 1, Intent(this, BackupService::class.java).setAction(CANCEL), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_backup)
            .setContentTitle("Backup delle foto")
            .setContentText(text)
            .setProgress(100, p?.percent ?: 0, p == null)
            .setContentIntent(openApp(this))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(null, "Annulla", cancel).build())
            .build()
    }

    companion object {
        private const val CHANNEL = "backup_progress"
        private const val ID = 43
        private const val CANCEL = "cancel"

        fun start(ctx: Context) {
            try {
                ctx.startForegroundService(Intent(ctx, BackupService::class.java))
            } catch (e: Exception) {
                // In background Android può rifiutare: la copia continua finché dura il lavoro
                Log.w("MLFoto", "Servizio di backup non avviato: ${e.message}")
            }
        }
    }
}

/** Quali avvisi mandare per il backup automatico. */
object Alerts {
    const val DAILY = "daily"
    const val EACH = "each"
    const val PROBLEMS = "problems"
    const val OFF = "off"
    private const val DONE = "backup_done"
    private const val PROBLEM = "backup_problem"
    private const val DAILY_ID = 45
    private const val PROBLEM_ID = 46
    private const val DAY = 24 * 60 * 60 * 1000L

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("backup_notify", Context.MODE_PRIVATE)

    fun copied(ctx: Context, mode: String, copied: Int) {
        val p = prefs(ctx)
        val today = LocalDate.now().toString()
        val total = (if (p.getString("day", "") == today) p.getInt("count", 0) else 0) + copied
        p.edit().putString("day", today).putInt("count", total).apply()
        when (mode) {
            DAILY -> show(ctx, DONE, DAILY_ID, "Backup foto", "${files(total)} oggi")
            EACH -> show(ctx, DONE, (System.currentTimeMillis() % 100_000).toInt() + 10_000, "Backup foto", files(copied))
        }
    }

    fun ok(ctx: Context) {
        prefs(ctx).edit().remove("failing").apply()
        ctx.getSystemService(NotificationManager::class.java).cancel(PROBLEM_ID)
    }

    /** Si avvisa solo se non riesce da più di un giorno. */
    fun failed(ctx: Context, mode: String, error: String) {
        val p = prefs(ctx)
        val now = System.currentTimeMillis()
        val since = p.getLong("failing", 0)
        if (since == 0L) p.edit().putLong("failing", now).apply()
        else if (mode != OFF && now - since >= DAY) show(ctx, PROBLEM, PROBLEM_ID, "Il backup delle foto non riesce da un giorno", error)
    }

    private fun files(n: Int) = if (n == 1) "1 file sincronizzato" else "$n file sincronizzati"

    private fun show(ctx: Context, channel: String, id: Int, title: String, text: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(DONE, "Backup riuscito", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(PROBLEM, "Problemi del backup", NotificationManager.IMPORTANCE_DEFAULT))
        nm.notify(
            id,
            Notification.Builder(ctx, channel).setSmallIcon(R.drawable.ic_stat_backup).setContentTitle(title)
                .setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(openApp(ctx)).setAutoCancel(true).setOnlyAlertOnce(true).build(),
        )
    }
}
