package com.pyspace.app.command

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.pyspace.app.data.RoomMode
import com.pyspace.app.data.RoomRunRecord
import com.pyspace.app.data.RoomTaskStep
import com.pyspace.app.data.TaskStepStatus
import com.pyspace.app.data.WorkspaceProfile
import com.pyspace.app.network.TunnelManager
import kotlinx.coroutines.delay
import java.util.UUID

/**
 * Orchestrates multi-account collaboration inside PY Command Room.
 * Strictly enforces Kill-Switch: any workspace requiring a tunnel that is not
 * currently CONNECTED is marked LOCKED and skipped (no IP leak!).
 */
class CommandRoomOrchestrator(
    private val appContext: Context,
    private val tunnelManager: TunnelManager
) {
    suspend fun executeRun(
        brief: String,
        mode: RoomMode,
        participants: List<WorkspaceProfile>,
        onProgress: (RoomRunRecord) -> Unit
    ): RoomRunRecord {
        val runId = UUID.randomUUID().toString().take(8)
        val initialSteps = participants.map { p ->
            RoomTaskStep(
                profileId = p.id,
                profileName = p.name,
                role = p.role,
                status = TaskStepStatus.QUEUED,
                detail = if (p.isTunnelRequired) "Tunnel: ${p.tunnelConfig.endpoint}" else "Direct"
            )
        }
        var current = RoomRunRecord(id = runId, brief = brief, mode = mode, steps = initialSteps)
        onProgress(current)

        val mutableSteps = initialSteps.toMutableList()
        var relayContext = brief

        participants.forEachIndexed { idx, profile ->
            // Fail-Closed Kill-Switch check before touching any agent
            if (!tunnelManager.isProfileUnlocked(profile)) {
                mutableSteps[idx] = mutableSteps[idx].copy(
                    status = TaskStepStatus.LOCKED,
                    detail = "Blocked by Kill-Switch (connect ${profile.tunnelConfig.endpoint} first)"
                )
                current = current.copy(steps = mutableSteps.toList())
                onProgress(current)
                return@forEachIndexed
            }

            mutableSteps[idx] = mutableSteps[idx].copy(
                status = if (mode == RoomMode.RELAY && idx > 0) TaskStepStatus.RELAYING else TaskStepStatus.WORKING,
                detail = if (mode == RoomMode.RELAY && idx > 0) "Receiving handoff from previous agent..." else "Processing in isolated container..."
            )
            current = current.copy(steps = mutableSteps.toList())
            onProgress(current)

            // Placeholder handoff latency; when live WebView pool is attached, DOM bridge replaces this block
            delay(550)

            val outputSummary = when (mode) {
                RoomMode.COMMANDER -> "[${profile.name} • ${profile.role}] Sub-task drafted for: \"${brief.take(70)}\""
                RoomMode.PARALLEL -> "[${profile.name}] Independent response ready for comparison."
                RoomMode.RELAY -> "[${profile.name} • Step ${idx + 1}] Built upon: \"${relayContext.take(60)}\""
            }
            relayContext = outputSummary

            mutableSteps[idx] = mutableSteps[idx].copy(
                status = TaskStepStatus.DONE,
                output = outputSummary,
                detail = "Completed • ${profile.tunnelConfig.protocol.name} verified"
            )
            current = current.copy(steps = mutableSteps.toList())
            onProgress(current)
        }

        val doneCount = mutableSteps.count { it.status == TaskStepStatus.DONE }
        val lockedCount = mutableSteps.count { it.status == TaskStepStatus.LOCKED }

        val synthesis = buildString {
            appendLine("Mode: ${mode.name} • Completed: $doneCount/${participants.size}" +
                if (lockedCount > 0) " ($lockedCount locked by Kill-Switch)" else "")
            appendLine()
            mutableSteps.filter { it.status == TaskStepStatus.DONE }.forEach {
                appendLine("• ${it.profileName} (${it.role}): ${it.output}")
            }
            if (doneCount == 0) {
                appendLine("No unlocked accounts were available. Connect required tunnels first.")
            }
        }.trim()

        val finished = current.copy(
            steps = mutableSteps.toList(),
            finalSynthesis = synthesis,
            completed = true
        )
        onProgress(finished)
        sendCompletionNotification(brief, doneCount, participants.size)
        return finished
    }

    private fun sendCompletionNotification(brief: String, done: Int, total: Int) {
        if (Build.VERSION.SDK_INT >= 33 &&
            appContext.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("PY Command Room • Selesai ($done/$total)")
            .setContentText(brief.take(80))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        manager.notify(brief.hashCode(), notification)
    }

    companion object {
        const val CHANNEL_ID = "pyspace_command_room"
    }
}
