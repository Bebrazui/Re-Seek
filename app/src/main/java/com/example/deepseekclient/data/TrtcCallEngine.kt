package com.example.deepseekclient.data

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Bundle
import com.tencent.liteav.device.TXDeviceManager
import com.tencent.trtc.TRTCCloud
import com.tencent.trtc.TRTCCloudDef
import com.tencent.trtc.TRTCCloudListener
import com.tencent.trtc.TRTCStatistics
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

sealed interface TrtcCallEvent {
    data object Connected : TrtcCallEvent
    data class AgentStateChanged(val state: Int, val roundId: String?) : TrtcCallEvent
    data class Volumes(val userLevel: Float, val speakerLevel: Float, val userSpeaking: Boolean) : TrtcCallEvent
    data class RemoteEnded(val reason: String) : TrtcCallEvent
    data class Error(val code: Int, val message: String) : TrtcCallEvent
    data object Disconnected : TrtcCallEvent
}

/**
 * Native Tencent TRTC audio call engine matching the official DeepSeek Android client
 * (`afb.java` / `dtb.java` / `zeb.java` / `xsb.java`, SDK 13.4.0.20477).
 */
class TrtcCallEngine(
    private val context: Context,
    private val onEvent: (TrtcCallEvent) -> Unit
) {
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var trtcCloud: TRTCCloud? = null
    private var activeRoom: TrtcCallRoomInfo? = null
    private var lastStateTimestamp: Long = -1L
    private var lastStateSeq: Int = -1
    private var greetingSent: Boolean = false
    private var entered: Boolean = false

    private val listener = object : TRTCCloudListener() {
        override fun onEnterRoom(result: Long) {
            if (result > 0) {
                entered = true
                onEvent(TrtcCallEvent.Connected)
            } else {
                onEvent(TrtcCallEvent.Error(result.toInt(), "Ошибка входа в комнату TRTC ($result)"))
            }
        }

        override fun onExitRoom(reason: Int) {
            entered = false
            onEvent(TrtcCallEvent.Disconnected)
        }

        override fun onError(errCode: Int, errMsg: String?, extraInfo: Bundle?) {
            onEvent(TrtcCallEvent.Error(errCode, errMsg?.ifBlank { "TRTC error $errCode" } ?: "TRTC error $errCode"))
        }

        override fun onRemoteUserEnterRoom(userId: String?) {
            val room = activeRoom ?: return
            if (!userId.isNullOrBlank() && (room.botId.isBlank() || userId == room.botId)) {
                trtcCloud?.muteRemoteAudio(userId, false)
                trtcCloud?.setRemoteAudioVolume(userId, 100)
                if (!greetingSent) {
                    greetingSent = true
                    sendReadyGreeting(room, userId)
                }
            }
        }

        override fun onUserAudioAvailable(userId: String?, available: Boolean) {
            if (!userId.isNullOrBlank() && available) {
                trtcCloud?.muteRemoteAudio(userId, false)
                trtcCloud?.setRemoteAudioVolume(userId, 100)
            }
        }

        override fun onAudioRouteChanged(newRoute: Int, oldRoute: Int) {
            val volumeType = when (newRoute) {
                1, 2 -> TXDeviceManager.TXSystemVolumeType.TXSystemVolumeTypeVOIP
                else -> TXDeviceManager.TXSystemVolumeType.TXSystemVolumeTypeMedia
            }
            trtcCloud?.deviceManager?.setSystemVolumeType(volumeType)
        }

        override fun onRecvCustomCmdMsg(userId: String?, cmdId: Int, seq: Int, message: ByteArray?) {
            if (message == null || cmdId != 1) return
            val room = activeRoom ?: return
            if (room.botId.isNotBlank() && userId != room.botId) return
            val text = String(message, Charsets.UTF_8)
            val json = runCatching { JSONObject(text) }.getOrNull() ?: return
            when (json.optInt("type", -1)) {
                MSG_AGENT_STATE -> {
                    val payload = json.optJSONObject("payload") ?: return
                    val ts = payload.optLong("timestamp", 0L)
                    if (ts < lastStateTimestamp || (ts == lastStateTimestamp && seq <= lastStateSeq)) return
                    lastStateTimestamp = ts
                    lastStateSeq = seq
                    val state = payload.optInt("state", -1)
                    val roundId = payload.optString("roundid").takeIf { it.isNotBlank() && it != "null" }
                    onEvent(TrtcCallEvent.AgentStateChanged(state, roundId))
                }
                MSG_META_INFO -> {
                    val payload = json.optJSONObject("payload") ?: return
                    val reason = payload.optString("reason")
                    if (reason.isNotBlank() && reason != "null") {
                        onEvent(TrtcCallEvent.RemoteEnded(formatEndReason(reason)))
                    }
                }
            }
        }

        override fun onUserVoiceVolume(userVolumes: ArrayList<TRTCCloudDef.TRTCVolumeInfo>?, totalVolume: Int) {
            val room = activeRoom ?: return
            var userVol = 0
            var userVad = false
            var botVol = 0
            userVolumes?.forEach { info ->
                val uid = info.userId.orEmpty()
                if (uid.isEmpty() || uid == room.userId) {
                    userVol = info.volume.coerceIn(0, 100)
                    userVad = info.vad == 1
                } else if (room.botId.isBlank() || uid == room.botId) {
                    botVol = info.volume.coerceIn(0, 100)
                }
            }
            onEvent(
                TrtcCallEvent.Volumes(
                    userLevel = userVol / 100f,
                    speakerLevel = botVol / 100f,
                    userSpeaking = userVad
                )
            )
        }

        override fun onConnectionLost() {
            onEvent(TrtcCallEvent.Error(-1, "Потеряно соединение с TRTC"))
        }

        override fun onStatistics(statistics: TRTCStatistics?) = Unit
    }

    fun start(room: TrtcCallRoomInfo, initiallyMuted: Boolean = false) {
        stop()
        activeRoom = room
        lastStateTimestamp = -1L
        lastStateSeq = -1
        greetingSent = false

        val cloud = TRTCCloud.sharedInstance(context.applicationContext)
        trtcCloud = cloud
        cloud.addListener(listener)

        val initialVolumeType = if (hasHeadsetOutput()) {
            TXDeviceManager.TXSystemVolumeType.TXSystemVolumeTypeVOIP
        } else {
            TXDeviceManager.TXSystemVolumeType.TXSystemVolumeTypeMedia
        }
        cloud.deviceManager?.setSystemVolumeType(initialVolumeType)
        cloud.setDefaultStreamRecvMode(false, false)
        cloud.setAudioPlayoutVolume(100)
        cloud.muteLocalAudio(initiallyMuted)
        cloud.callExperimentalAPI("{\"api\":\"setAudioQualityEx\",\"params\":{\"audioScene\":64}}")

        val evalParams = TRTCCloudDef.TRTCAudioVolumeEvaluateParams().apply {
            interval = 100
            enableVadDetection = true
        }
        cloud.enableAudioVolumeEvaluation(true, evalParams)
        cloud.startLocalAudio(TRTCCloudDef.TRTC_AUDIO_QUALITY_SPEECH)

        val params = TRTCCloudDef.TRTCParams().apply {
            sdkAppId = room.sdkAppId
            userId = room.userId
            userSig = room.userSig
            strRoomId = room.roomId
        }
        cloud.enterRoom(params, TRTCCloudDef.TRTC_APP_SCENE_AUDIOCALL)
    }

    fun setMuted(muted: Boolean) {
        trtcCloud?.muteLocalAudio(muted)
    }

    fun sendInterrupt(): Boolean {
        val room = activeRoom ?: return false
        val cloud = trtcCloud ?: return false
        if (!entered || room.botId.isBlank()) return false
        val payload = JSONObject()
            .put("id", UUID.randomUUID().toString())
            .put("timestamp", System.currentTimeMillis())
        val msg = JSONObject()
            .put("type", MSG_INTERRUPT)
            .put("sender", room.userId)
            .put("receiver", JSONArray().put(room.botId))
            .put("payload", payload)
        return cloud.sendCustomCmdMsg(2, msg.toString().toByteArray(Charsets.UTF_8), true, true)
    }

    private fun sendReadyGreeting(room: TrtcCallRoomInfo, targetBotId: String) {
        val cloud = trtcCloud ?: return
        val payload = JSONObject()
            .put("id", UUID.randomUUID().toString())
            .put("taskid", room.taskId.orEmpty())
            .put("timestamp", System.currentTimeMillis())
            .put("data", JSONObject())
        val msg = JSONObject()
            .put("type", MSG_CLIENT_READY)
            .put("sender", room.userId)
            .put("receiver", JSONArray().put(targetBotId))
            .put("payload", payload)
        cloud.sendCustomCmdMsg(2, msg.toString().toByteArray(Charsets.UTF_8), true, true)
    }

    fun stop() {
        val cloud = trtcCloud
        trtcCloud = null
        activeRoom = null
        entered = false
        if (cloud != null) {
            runCatching { cloud.muteAllRemoteAudio(true) }
            runCatching { cloud.stopLocalAudio() }
            runCatching {
                val evalParams = TRTCCloudDef.TRTCAudioVolumeEvaluateParams().apply {
                    interval = 100
                    enableVadDetection = true
                }
                cloud.enableAudioVolumeEvaluation(false, evalParams)
            }
            runCatching { cloud.exitRoom() }
            runCatching { cloud.removeListener(listener) }
            runCatching { TRTCCloud.destroySharedInstance() }
        }
    }

    private fun hasHeadsetOutput(): Boolean {
        val devices = runCatching { audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull()
            ?: return false
        return devices.any { dev ->
            dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                dev.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                dev.type == AudioDeviceInfo.TYPE_BLE_HEADSET
        }
    }

    private fun formatEndReason(reason: String): String = when (reason) {
        "daily_quota" -> "Дневной лимит звонков исчерпан"
        "idle_timeout" -> "Долго не было звука — звонок завершён"
        "context_length" -> "Достигнут лимит длины диалога"
        "superseded" -> "Звонок перехвачен на другом устройстве"
        "account_restricted" -> "Ограничение аккаунта"
        "provider_error", "inference_error" -> "Ошибка голосового сервиса DeepSeek"
        else -> "Звонок завершён ($reason)"
    }

    companion object {
        const val MSG_AGENT_STATE = 10001
        const val MSG_META_INFO = 10002
        const val MSG_INTERRUPT = 20001
        const val MSG_CLIENT_READY = 20011
    }
}
