package com.pyspace.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.pyspace.app.command.CommandRoomOrchestrator
import com.pyspace.app.data.PySpaceRepository
import com.pyspace.app.network.TunnelManager
import com.pyspace.app.webview.IsolatedWebViewManager

class PySpaceApp : Application() {
    lateinit var repository: PySpaceRepository
        private set
    lateinit var tunnelManager: TunnelManager
        private set
    lateinit var webViewManager: IsolatedWebViewManager
        private set
    lateinit var commandRoom: CommandRoomOrchestrator
        private set

    override fun onCreate() {
        super.onCreate()
        repository = PySpaceRepository(this)
        tunnelManager = TunnelManager(this)
        webViewManager = IsolatedWebViewManager(this)
        commandRoom = CommandRoomOrchestrator(this, tunnelManager)
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CommandRoomOrchestrator.CHANNEL_ID,
                "PY Command Room",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifications when multi-agent tasks finish"
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }
}
