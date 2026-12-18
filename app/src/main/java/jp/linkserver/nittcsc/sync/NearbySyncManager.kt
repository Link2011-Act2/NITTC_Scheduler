package jp.linkserver.nittcsc.sync

import jp.linkserver.nittcsc.BuildConfig
import android.content.Context
import android.os.Build
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import jp.linkserver.nittcsc.R
import jp.linkserver.nittcsc.data.CURRENT_SYNC_PROTOCOL_VERSION
import jp.linkserver.nittcsc.data.ownerDigests
import jp.linkserver.nittcsc.data.SchedulerRepository
import jp.linkserver.nittcsc.data.SYNC_PROTOCOL_VERSION_KEY
import jp.linkserver.nittcsc.data.requireCurrentSyncProtocol
import jp.linkserver.nittcsc.data.syncDatasetKeys
import jp.linkserver.nittcsc.sync.SyncChoice
import jp.linkserver.nittcsc.sync.SyncConflict
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

enum class NearbyPhase { IDLE, SEARCHING, AUTH_CONFIRM, SYNCING, CONFLICT, DONE, ERROR }

data class NearbyEndpoint(
    val endpointId: String,
    val name: String
)

data class NearbyState(
    val phase: NearbyPhase = NearbyPhase.IDLE,
    val discoveredEndpoints: List<NearbyEndpoint> = emptyList(),
    val pendingAuthCode: String? = null,
    val pendingEndpointId: String? = null,
    val pendingEndpointName: String? = null,
    val message: String = "",
    val isError: Boolean = false,
    val pendingConflicts: List<SyncConflict> = emptyList(),
    val autoNewerConflictPreview: Boolean = false,
    val pendingLocalPayload: String? = null,
    val pendingRemotePayload: String? = null
)

class NearbySyncManager(
    context: Context,
    private val repository: SchedulerRepository
) {
    private val appContext = context.applicationContext
    private val connectionsClient = Nearby.getConnectionsClient(appContext)
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _state = MutableStateFlow(NearbyState())
    val state: StateFlow<NearbyState> = _state.asStateFlow()

    companion object {
        private const val SERVICE_ID = "jp.linkserver.nittcsc.nearby_sync"
        private val STRATEGY = Strategy.P2P_CLUSTER
        private const val MESSAGE_TYPE_HANDSHAKE = "sync_handshake"
        private const val MESSAGE_TYPE_SYNC = "sync"
        private const val MESSAGE_TYPE_MERGED = "sync_merged"
        private const val MERGED_WAIT_TIMEOUT_MS = 180_000L
    }

    private var localName: String = Build.MODEL
    var conflictAutoNewerFirst: Boolean = false
    private var connection: NearbyAttachmentWire? = null

    private fun wire(endpointId: String) = checkNotNull(connection?.takeIf { it.endpoint == endpointId })
    private fun closeConnection() { connection?.close(); connection = null }
    private var standbyActive = false
    private val requestedConnectionIds = mutableSetOf<String>()
    private val endpointInitiatorMap = mutableMapOf<String, Boolean>()

    fun setLocalName(name: String) {
        localName = name.ifBlank { Build.MODEL }
    }

    /** アプリ起動中は常に広告を流してほかの端末から見つけられるようにする（検索画面を開かなくてもよい）。 */
    fun startStandbyAdvertising() {
        if (BuildConfig.LEGACY) return
        if (standbyActive || _state.value.phase != NearbyPhase.IDLE) return
        // 無線がOFFの場合は、ユーザー操作なしに設定画面を出さず待受を見送る。
        if (!readNearbyRadioState(appContext).isReady) return
        standbyActive = true
        val advOptions = AdvertisingOptions.Builder().setStrategy(STRATEGY).build()
        connectionsClient.startAdvertising(localName, SERVICE_ID, connectionLifecycleCallback, advOptions)
            .addOnFailureListener {
                // 失敗時（パーミッション未付与など）はフラグをリセットして再試行を可能にする
                standbyActive = false
            }
    }

    fun stopStandbyAdvertising() {
        if (!standbyActive) return
        standbyActive = false
        // 検索中でない場合のみ広告を止める
        if (_state.value.phase == NearbyPhase.IDLE) {
            connectionsClient.stopAdvertising()
        }
    }

    fun startSearching() {
        // UI以外から呼ばれた場合や、確認直後に無線がOFFになった場合にも開始しない。
        if (!readNearbyRadioState(appContext).isReady) {
            _state.value = NearbyState(
                phase = NearbyPhase.ERROR,
                message = appContext.getString(R.string.nearby_radio_required_error),
                isError = true
            )
            return
        }
        closeConnection()

        _state.value = NearbyState(phase = NearbyPhase.SEARCHING, message = "近くのデバイスを検索中...")

        // 既存の探索/広告が残っていると STATUS_ALREADY_DISCOVERING になるため先に停止する
        connectionsClient.stopDiscovery()
        // スタンバイ広告はいったん止めてから正式な広告を開始する（同一 SERVICE_ID で重複しないよう）
        connectionsClient.stopAdvertising()
        standbyActive = false

        val advOptions = AdvertisingOptions.Builder().setStrategy(STRATEGY).build()
        connectionsClient.startAdvertising(localName, SERVICE_ID, connectionLifecycleCallback, advOptions)
            .addOnFailureListener { e ->
                _state.value = _state.value.copy(
                    phase = NearbyPhase.ERROR,
                    message = "アドバタイズ開始失敗: ${e.message}",
                    isError = true
                )
            }

        val discOptions = DiscoveryOptions.Builder().setStrategy(STRATEGY).build()
        connectionsClient.startDiscovery(SERVICE_ID, endpointDiscoveryCallback, discOptions)
            .addOnFailureListener { e ->
                _state.value = _state.value.copy(
                    phase = NearbyPhase.ERROR,
                    message = "検索開始失敗: ${e.message}",
                    isError = true
                )
            }
    }

    fun requestConnectionTo(endpoint: NearbyEndpoint) {
        requestedConnectionIds += endpoint.endpointId
        _state.value = _state.value.copy(
            pendingEndpointId = endpoint.endpointId,
            pendingEndpointName = endpoint.name,
            message = "${endpoint.name} に接続要求を送信中...",
            isError = false
        )
        connectionsClient.requestConnection(localName, endpoint.endpointId, connectionLifecycleCallback)
            .addOnFailureListener { e ->
                requestedConnectionIds -= endpoint.endpointId
                _state.value = _state.value.copy(
                    pendingEndpointId = null,
                    pendingEndpointName = null,
                    message = "接続要求失敗: ${e.message}",
                    isError = true
                )
            }
    }

    fun acceptConnection() {
        val endpointId = _state.value.pendingEndpointId ?: return
        if (connection?.endpoint == endpointId) return
        closeConnection()
        connection = NearbyAttachmentWire(appContext, connectionsClient, endpointId) { percent ->
            if (_state.value.phase == NearbyPhase.SYNCING) _state.value = _state.value.copy(
                message = appContext.getString(R.string.sync_file_percent, percent))
        }
        connectionsClient.acceptConnection(endpointId, payloadCallback)
        _state.value = _state.value.copy(
            pendingAuthCode = null,
            message = "承認しました。相手の確認を待っています..."
        )
    }

    fun rejectConnection() {
        val endpointId = _state.value.pendingEndpointId ?: return
        connectionsClient.rejectConnection(endpointId)
        requestedConnectionIds -= endpointId
        endpointInitiatorMap.remove(endpointId)
        // 検索中に割り込んできた場合は SEARCHING に戻す、スタンバイ中は IDLE に戻す
        val nextPhase = if (standbyActive || _state.value.discoveredEndpoints.isEmpty()) NearbyPhase.IDLE else NearbyPhase.SEARCHING
        _state.value = _state.value.copy(
            phase = nextPhase,
            pendingAuthCode = null,
            pendingEndpointId = null,
            pendingEndpointName = null,
            message = "接続を拒否しました。"
        )
    }

    fun stopAll() {
        connectionsClient.stopAdvertising()
        connectionsClient.stopDiscovery()
        connectionsClient.stopAllEndpoints()
        closeConnection()
        requestedConnectionIds.clear()
        endpointInitiatorMap.clear()
        scope.cancel()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        standbyActive = false
        _state.value = NearbyState()
    }

    private val connectionLifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            if (connection != null || (_state.value.pendingAuthCode != null && _state.value.pendingEndpointId != endpointId)) {
                connectionsClient.rejectConnection(endpointId)
                return
            }
            endpointInitiatorMap[endpointId] = requestedConnectionIds.contains(endpointId)
            _state.value = _state.value.copy(
                phase = NearbyPhase.AUTH_CONFIRM,
                pendingEndpointId = endpointId,
                pendingEndpointName = info.endpointName,
                pendingAuthCode = info.authenticationDigits,
                message = "${info.endpointName} から接続要求があります。"
            )
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            if (result.status.isSuccess) {
                endpointInitiatorMap[endpointId] = endpointInitiatorMap[endpointId] ?: requestedConnectionIds.contains(endpointId)
                if (connection?.endpoint != endpointId) { connectionsClient.disconnectFromEndpoint(endpointId); return }
                _state.value = _state.value.copy(
                    phase = NearbyPhase.SYNCING,
                    pendingEndpointId = endpointId,
                    pendingAuthCode = null,
                    message = "接続しました。同期中..."
                )
                scope.launch { performSync(endpointId) }
            } else {
                _state.value = _state.value.copy(
                    phase = NearbyPhase.ERROR,
                    pendingEndpointId = null,
                    pendingAuthCode = null,
                    message = "接続失敗: ${result.status.statusMessage ?: "不明なエラー"}",
                    isError = true
                )
                if (connection?.endpoint == endpointId) closeConnection()
                requestedConnectionIds -= endpointId
                endpointInitiatorMap.remove(endpointId)
            }
        }

        override fun onDisconnected(endpointId: String) {
            if (connection?.endpoint != endpointId) return
            closeConnection()
            requestedConnectionIds -= endpointId
            endpointInitiatorMap.remove(endpointId)
            val current = _state.value
            if (current.phase != NearbyPhase.DONE && current.phase != NearbyPhase.ERROR) {
                _state.value = current.copy(
                    phase = NearbyPhase.IDLE,
                    pendingEndpointId = null,
                    message = "切断されました。"
                )
            }
        }
    }

    private val endpointDiscoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            val endpoint = NearbyEndpoint(endpointId, info.endpointName)
            val updated = _state.value.discoveredEndpoints
                .filterNot { it.endpointId == endpointId } + endpoint
            _state.value = _state.value.copy(discoveredEndpoints = updated)
        }

        override fun onEndpointLost(endpointId: String) {
            val updated = _state.value.discoveredEndpoints
                .filterNot { it.endpointId == endpointId }
            _state.value = _state.value.copy(discoveredEndpoints = updated)
        }
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            connection?.takeIf { it.endpoint == endpointId }?.received(payload)
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            connection?.takeIf { it.endpoint == endpointId }?.update(update)
        }
    }

    private suspend fun performSync(endpointId: String) {
        try {
            val isInitiator = endpointInitiatorMap[endpointId] == true
            val handshakeOutgoing = JSONObject()
                .put("type", MESSAGE_TYPE_HANDSHAKE)
                .put(SYNC_PROTOCOL_VERSION_KEY, CURRENT_SYNC_PROTOCOL_VERSION)
            wire(endpointId).sendControl(handshakeOutgoing)

            val handshakeIncoming = withTimeoutOrNull(15 * 60_000L) {
                wire(endpointId).readControl()
            } ?: throw Exception("タイムアウト: 相手の同期バージョンを確認できませんでした。")
            requireCurrentSyncProtocol(handshakeIncoming)
            if (handshakeIncoming.optString("type") != MESSAGE_TYPE_HANDSHAKE) {
                throw Exception("不正な同期開始データを受信しました。")
            }

            val localPayload = withContext(Dispatchers.IO) { repository.exportSyncPayload() }
            val outgoing = JSONObject()
                .put("type", MESSAGE_TYPE_SYNC)
                .put("payload", localPayload)
            wire(endpointId).sendControl(outgoing)

            val incoming = withTimeoutOrNull(15 * 60_000L) {
                wire(endpointId).readControl()
            } ?: throw Exception("タイムアウト: 相手からのデータを受信できませんでした。")

            if (incoming.optString("type") != MESSAGE_TYPE_SYNC) {
                throw Exception("不正なデータを受信しました。")
            }

            val remotePayload = incoming.getJSONObject("payload")
            val peer = repository.registeredPeer(remotePayload.getJSONObject("device").optString("deviceId"))
            val conflicts = withContext(Dispatchers.Default) {
                payloadCoordinator.detectConflicts(localPayload, remotePayload, peer, !conflictAutoNewerFirst)
            }
            val preview = conflictAutoNewerFirst && conflicts.none { it.needsChoice }

            if (conflicts.isNotEmpty()) {
                if (isInitiator) {
                    // 送信元のみユーザーに競合解決または自動優先内容の確認を委ねる
                    val (localJson, remoteJson) = withContext(Dispatchers.Default) {
                        localPayload.toString() to remotePayload.toString()
                    }
                    _state.value = _state.value.copy(
                        phase = NearbyPhase.CONFLICT,
                        message = if (preview) {
                            "新しいデータを優先する内容を確認してください。"
                        } else {
                            "競合があります。"
                        },
                        pendingConflicts = conflicts,
                        autoNewerConflictPreview = preview,
                        pendingLocalPayload = localJson,
                        pendingRemotePayload = remoteJson
                    )
                } else {
                    // 受信側は送信元の選択結果（確定マージ）を待つ
                    _state.value = _state.value.copy(
                        phase = NearbyPhase.SYNCING,
                        message = "相手端末の競合解決を待っています..."
                    )
                    applyMergedFromPeerAndVerify(endpointId, localPayload, peer?.deviceId)
                }
            } else {
                if (isInitiator) applySyncAndVerify(endpointId, localPayload, remotePayload, emptyMap())
                else applyMergedFromPeerAndVerify(endpointId, localPayload, peer?.deviceId)
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) { syncFailed(endpointId, e) }
          catch (e: kotlinx.coroutines.CancellationException) { throw e }
          catch (e: Exception) { syncFailed(endpointId, e) }
    }

    private fun syncFailed(endpointId: String, error: Exception) {
        if (connection?.endpoint != endpointId) return
        android.util.Log.w("NearbySync", "同期失敗: ${error.javaClass.simpleName}")
        closeConnection()
        connectionsClient.disconnectFromEndpoint(endpointId)
        _state.value = _state.value.copy(phase = NearbyPhase.ERROR, isError = true,
            message = if (error is jp.linkserver.nittcsc.data.SyncProtocolMismatchException) error.message.orEmpty()
                      else if (error is jp.linkserver.nittcsc.data.StaleSyncSnapshot) appContext.getString(R.string.sync_files_changed)
                      else appContext.getString(R.string.sync_files_failed))
    }

    fun applyConflictResolutions(resolutions: Map<String, SyncChoice>) {
        if (_state.value.phase != NearbyPhase.CONFLICT) return
        val localStr = _state.value.pendingLocalPayload ?: return
        val remoteStr = _state.value.pendingRemotePayload ?: return
        val endpointId = _state.value.pendingEndpointId ?: return
        _state.value = _state.value.copy(phase = NearbyPhase.SYNCING)
        scope.launch {
            try {
                val (local, remote) = withContext(Dispatchers.Default) {
                    JSONObject(localStr) to JSONObject(remoteStr)
                }
                applySyncAndVerify(endpointId, local, remote, resolutions)
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) { syncFailed(endpointId, e) }
          catch (e: kotlinx.coroutines.CancellationException) { throw e }
              catch (e: Exception) { syncFailed(endpointId, e) }
        }
    }

    private suspend fun applySyncAndVerify(
        endpointId: String,
        localPayload: JSONObject,
        remotePayload: JSONObject,
        resolutions: Map<String, SyncChoice>
    ) {
        val merged = withContext(Dispatchers.IO) {
            payloadCoordinator.buildMergedPayload(localPayload, remotePayload,
                remotePayload.getJSONObject("device").optString("deviceId"), resolutions)
        }
        wire(endpointId).sendControl(JSONObject().put("type", MESSAGE_TYPE_MERGED).put("payload", merged))
        transferAndApply(endpointId, localPayload, merged, true, remotePayload.getJSONObject("device").optString("deviceId"))
    }

    private suspend fun transferAndApply(endpointId: String, local: JSONObject, merged: JSONObject, initiator: Boolean, peerId: String?) {
        requireCurrentSyncProtocol(merged)
        _state.value = _state.value.copy(phase = NearbyPhase.SYNCING)
        exchangeAndVerify(repository, local, merged, initiator, wire(endpointId), peerId) { done, total ->
            _state.value = _state.value.copy(message = appContext.getString(R.string.sync_file_count, done, total))
        }
        val result = withContext(Dispatchers.Default) { appContext.recordSyncResult(local, merged) }
        _state.value = _state.value.copy(phase = NearbyPhase.DONE, message = result,
            pendingConflicts = emptyList(), autoNewerConflictPreview = false,
            pendingLocalPayload = null, pendingRemotePayload = null)
    }

    private suspend fun applyMergedFromPeerAndVerify(endpointId: String, local: JSONObject, peerId: String?) {
        val mergedIncoming = withTimeoutOrNull(MERGED_WAIT_TIMEOUT_MS) {
            wire(endpointId).readControl()
        } ?: throw Exception("タイムアウト: 相手の競合解決結果を受信できませんでした。")

        if (mergedIncoming.optString("type") != MESSAGE_TYPE_MERGED) {
            throw Exception("不正な競合解決結果を受信しました。")
        }
        val mergedPayload = mergedIncoming.getJSONObject("payload")

        transferAndApply(endpointId, local, mergedPayload, false, peerId)

    }

    private val payloadCoordinator = SyncPayloadCoordinator()
}
