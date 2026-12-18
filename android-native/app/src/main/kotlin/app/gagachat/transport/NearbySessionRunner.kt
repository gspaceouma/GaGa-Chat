package app.gagachat.transport

import app.gagachat.core.common.di.ApplicationScope
import app.gagachat.core.common.result.AppResult
import app.gagachat.core.data.repository.AuthRepository
import app.gagachat.core.data.repository.MessageRepository
import app.gagachat.core.data.repository.NearbyMediaAttachment
import app.gagachat.core.data.repository.NearbyMediaAlbumSource
import app.gagachat.core.data.repository.NearbyMessageTransport
import app.gagachat.core.data.repository.NearbyPairingQr
import app.gagachat.core.data.repository.NearbyPeerDevice
import app.gagachat.core.data.repository.NearbyTransportKind
import app.gagachat.core.data.repository.NearbyTransportSessionState
import app.gagachat.core.database.dao.ConversationDao
import app.gagachat.core.model.Message
import app.gagachat.core.model.MessageStatus
import app.gagachat.core.model.MessageType
import android.bluetooth.BluetoothSocket
import android.bluetooth.BluetoothServerSocket
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.Socket
import java.net.ServerSocket
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.UUID
import java.security.MessageDigest
import java.io.FileInputStream
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.net.wifi.p2p.WifiP2pDevice
import androidx.core.content.ContextCompat
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Owns one authenticated nearby socket session and routes received messages
 * through MessageRepository. Outgoing text and media are acknowledged only after
 * the receiving repository confirms persistence. The socket must already have
 * been established by Wi-Fi Direct or Bluetooth discovery. The secure handshake
 * produces a shared fingerprint; no message is accepted until the user confirms it.
 */
@Singleton
class NearbySessionRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val authRepository: AuthRepository,
    private val conversationDao: ConversationDao,
    private val messageRepository: MessageRepository,
    @ApplicationScope private val applicationScope: CoroutineScope,
) : NearbyMessageTransport {
    private val lock = Mutex()
    /** Serializes outgoing frames without blocking disconnect from closing a stalled socket. */
    private val sendMutex = Mutex()
    private val _state = MutableStateFlow<NearbyTransportSessionState>(NearbyTransportSessionState.Disconnected)
    override val state: StateFlow<NearbyTransportSessionState> = _state.asStateFlow()

    @Volatile private var relay: NearbyMessageRelay? = null
    @Volatile private var channel: NearbySecureChannel? = null
    private var receiveJob: Job? = null
    private val pendingMediaAcks = ConcurrentHashMap<String, CompletableDeferred<NearbyMediaTransferAck>>()
    private val pendingTextAcks = ConcurrentHashMap<String, CompletableDeferred<NearbyMessageAck>>()
    private var confirmationTimeoutJob: Job? = null
    private var sessionScope: CoroutineScope? = null
    private val socketConnector by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { NearbySocketConnector(context) }
    private val discovery by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { NearbyDiscoveryController(context) }
    private val bluetoothManager by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    }
    private val _discoveredPeers = MutableStateFlow<List<NearbyPeerDevice>>(emptyList())
    override val discoveredPeers: StateFlow<List<NearbyPeerDevice>> = _discoveredPeers.asStateFlow()
    private val _pairingQr = MutableStateFlow<NearbyPairingQr?>(null)
    override val pairingQr: StateFlow<NearbyPairingQr?> = _pairingQr.asStateFlow()
    private var discoveryReceiver: BroadcastReceiver? = null
    private var hostAcceptJob: Job? = null
    private var hostServer: Closeable? = null
    private var pendingPairing: PendingPairing? = null
    private val wifiPeers = mutableMapOf<String, WifiP2pDevice>()

    private data class PendingPairing(
        val secret: ByteArray,
        val conversationId: String,
        val peerUserId: String,
        val transport: NearbyTransportKind,
        val expiresAtEpochMillis: Long,
    )

    private data class PendingMediaSend(
        val channel: NearbySecureChannel,
        val peerUserId: String,
        val conversationId: String,
        val localPath: String,
        val mimeType: String,
    )

    override suspend fun createPairingQr(
        conversationId: String,
        peerUserId: String,
        transport: NearbyTransportKind,
    ): Result<NearbyPairingQr> = try {
        val localUserId = authRepository.sessionFlow.value?.userId
            ?: error("Sign in before creating a nearby pairing code.")
        require(localUserId.isNotBlank() && peerUserId.isNotBlank() && localUserId != peerUserId)
        val members = conversationDao.getMembers(conversationId).map { it.userId }.toSet()
        require(localUserId in members && peerUserId in members) {
            "Both accounts must belong to this conversation."
        }
        stopDiscovery()
        cancelHostAccept()
        pendingPairing?.secret?.fill(0)
        pendingPairing = null
        val (payload, secret) = NearbyPairingToken.createPayload(
            hostUserId = localUserId,
            intendedPeerUserId = peerUserId,
            conversationId = conversationId,
            transport = transport.name,
        )
        val acceptSecret = secret.copyOf()
        val server: Closeable
        when (transport) {
            NearbyTransportKind.BLUETOOTH -> {
                check(discovery.hasBluetoothHostPermissions()) {
                    "Allow Bluetooth connect and advertise permissions first."
                }
                server = openBluetoothServer()
                // BLE advertises only the GaGa service UUID. The QR carries
                // the pairing secret; RFCOMM remains the encrypted data channel.
                runCatching {
                    discovery.startBleAdvertising(
                        NearbyDiscoveryController.GAGA_NEARBY_SERVICE_UUID,
                        onStarted = {},
                        onFailure = {},
                    )
                }
                hostAcceptJob = applicationScope.launch {
                    try {
                        withTimeout(120_000L) {
                            acceptBluetooth(server as android.bluetooth.BluetoothServerSocket,
                                acceptSecret, conversationId, peerUserId)
                        }
                    } catch (cancelled: CancellationException) {
                        acceptSecret.fill(0)
                        throw cancelled
                    } catch (failure: Exception) {
                        acceptSecret.fill(0)
                        if (_state.value == NearbyTransportSessionState.Disconnected) {
                            _state.value = NearbyTransportSessionState.Failed(
                                failure.message?.take(180) ?: "Nearby pairing expired.",
                            )
                        }
                    } finally {
                        runCatching { server.close() }
                        discovery.stopBleAdvertising()
                        if (hostServer === server) hostServer = null
                        _pairingQr.value = null
                    }
                }
            }
            NearbyTransportKind.WIFI_DIRECT -> {
                check(discovery.hasWifiDirectPermissions()) {
                    "Allow Nearby Wi-Fi devices permission first."
                }
                awaitWifiGroupCreated()
                server = openWifiDirectServer()
                hostAcceptJob = applicationScope.launch {
                    try {
                        withTimeout(120_000L) {
                            acceptWifiDirect(server as ServerSocket, acceptSecret, conversationId, peerUserId)
                        }
                    } catch (cancelled: CancellationException) {
                        acceptSecret.fill(0)
                        throw cancelled
                    } catch (failure: Exception) {
                        acceptSecret.fill(0)
                        if (_state.value == NearbyTransportSessionState.Disconnected) {
                            _state.value = NearbyTransportSessionState.Failed(
                                failure.message?.take(180) ?: "Nearby pairing expired.",
                            )
                        }
                    } finally {
                        runCatching { server.close() }
                        if (hostServer === server) hostServer = null
                        _pairingQr.value = null
                    }
                }
            }
        }
        hostServer = server
        secret.fill(0)
        val qr = NearbyPairingQr(
            value = NearbyPairingToken.encodePayload(payload),
            expiresAtEpochMillis = payload.expiresAtEpochMillis,
            transport = transport,
        )
        _pairingQr.value = qr
        Result.success(qr)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }

    override suspend fun consumePairingQr(
        value: String,
        conversationId: String,
        peerUserId: String,
    ): Result<Unit> = try {
        val localUserId = authRepository.sessionFlow.value?.userId
            ?: error("Sign in before scanning a nearby pairing code.")
        val decoded = NearbyPairingToken.decodePayload(
            encoded = value.trim(),
            expectedLocalUserId = localUserId,
            expectedPeerUserId = peerUserId,
            expectedConversationId = conversationId,
        )
        val members = conversationDao.getMembers(conversationId).map { it.userId }.toSet()
        require(localUserId in members && peerUserId in members) {
            "Both accounts must belong to this conversation."
        }
        pendingPairing?.secret?.fill(0)
        val decodedTransport = runCatching { NearbyTransportKind.valueOf(decoded.payload.transport) }
            .getOrElse { error("Unsupported nearby transport in QR.") }
        pendingPairing = PendingPairing(
            secret = decoded.pairingSecret,
            conversationId = conversationId,
            peerUserId = peerUserId,
            transport = decodedTransport,
            expiresAtEpochMillis = decoded.payload.expiresAtEpochMillis,
        )
        _pairingQr.value = null
        Result.success(Unit)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }

    override suspend fun startDiscovery(transport: NearbyTransportKind): Result<Unit> = try {
        stopDiscovery()
        _discoveredPeers.value = emptyList()
        val selectedTransport = pendingPairing?.transport ?: transport
        when (selectedTransport) {
            NearbyTransportKind.BLUETOOTH -> {
                check(discovery.hasBluetoothPermissions()) { "Allow Bluetooth scan and connect permissions first." }
                val receiver = discovery.createBluetoothReceiver(
                    onDeviceFound = { device ->
                        runCatching {
                            val name = device.name?.takeIf { it.isNotBlank() } ?: "Nearby Bluetooth device"
                            _discoveredPeers.update { old ->
                                (old.filterNot { it.id == device.address } + NearbyPeerDevice(
                                    id = device.address, name = name, transport = NearbyTransportKind.BLUETOOTH,
                                )).sortedBy { it.name.lowercase() }
                            }
                        }
                    },
                    onDiscoveryFinished = { /* Keep the results visible; the user can rescan. */ },
                )
                registerDiscoveryReceiver(receiver, discovery.bluetoothIntentFilter())
                check(discovery.startBluetoothDiscovery()) { "Bluetooth discovery could not start. Check Bluetooth is on." }
                // BLE discovery is additive; if the device lacks BLE support,
                // the existing classic Bluetooth inquiry remains usable.
                runCatching {
                    discovery.startBleDiscovery(
                        NearbyDiscoveryController.GAGA_NEARBY_SERVICE_UUID,
                        onPeerFound = { device, _ ->
                            runCatching {
                                val name = device.name?.takeIf { it.isNotBlank() } ?: "GaGa nearby device"
                                _discoveredPeers.update { old ->
                                    (old.filterNot { it.id == device.address } + NearbyPeerDevice(
                                        id = device.address,
                                        name = name,
                                        transport = NearbyTransportKind.BLUETOOTH,
                                    )).sortedBy { it.name.lowercase() }
                                }
                            }
                        },
                        onFailure = { /* Classic Bluetooth discovery remains available as a fallback. */ },
                    )
                }
            }
            NearbyTransportKind.WIFI_DIRECT -> {
                check(discovery.hasWifiDirectPermissions()) { "Allow Nearby Wi-Fi devices permission first." }
                val receiver = discovery.createWifiP2pReceiver(
                    onPeersChanged = {
                        discovery.requestWifiDirectPeers { peers -> updateWifiPeers(peers) }
                    },
                    onConnectionChanged = {
                        discovery.requestWifiDirectPeers { peers -> updateWifiPeers(peers) }
                    },
                )
                registerDiscoveryReceiver(receiver, discovery.wifiP2pIntentFilter())
                discovery.discoverWifiDirectPeers(
                    onStarted = { discovery.requestWifiDirectPeers { peers -> updateWifiPeers(peers) } },
                    onFailure = { reason -> _state.value = NearbyTransportSessionState.Failed("Wi-Fi Direct discovery failed ($reason).") },
                )
            }
        }
        Result.success(Unit)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }

    override suspend fun connectToPeer(deviceId: String): Result<Unit> = try {
        val pairing = pendingPairing ?: error("Scan the other phone's GaGa nearby QR code first.")
        if (System.currentTimeMillis() >= pairing.expiresAtEpochMillis) {
            pairing.secret.fill(0)
            pendingPairing = null
            error("Nearby pairing code expired. Scan a new QR code.")
        }
        require(deviceId.isNotBlank())
        val result = when (pairing.transport) {
            NearbyTransportKind.BLUETOOTH -> {
                val device = bluetoothManager?.adapter?.getRemoteDevice(deviceId)
                    ?: error("Bluetooth device is unavailable.")
                connectBluetooth(device, pairing.secret.copyOf(), pairing.conversationId, pairing.peerUserId)
            }
            NearbyTransportKind.WIFI_DIRECT -> {
                val peer = wifiPeers[deviceId] ?: error("Wi-Fi Direct peer is no longer available. Rescan nearby devices.")
                val connected = awaitWifiPeerConnection(peer)
                if (!connected.groupFormed || connected.groupOwnerAddress == null) {
                    error("Wi-Fi Direct connection did not form a group.")
                }
                connectWifiDirect(
                    connected.groupOwnerAddress,
                    pairing.secret.copyOf(),
                    pairing.conversationId,
                    pairing.peerUserId,
                )
            }
        }
        if (result.isSuccess) {
            pairing.secret.fill(0)
            pendingPairing = null
            stopDiscovery()
        }
        result
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Result.failure(failure)
    }

    override suspend fun stopDiscovery() {
        discovery.stopBluetoothDiscovery()
        discovery.stopBleDiscovery()
        discoveryReceiver?.let { receiver -> runCatching { context.unregisterReceiver(receiver) } }
        discoveryReceiver = null
        wifiPeers.clear()
    }

    private fun registerDiscoveryReceiver(receiver: BroadcastReceiver, filter: IntentFilter) {
        discoveryReceiver?.let { old -> runCatching { context.unregisterReceiver(old) } }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        discoveryReceiver = receiver
    }

    private fun updateWifiPeers(peers: Collection<WifiP2pDevice>) {
        wifiPeers.clear()
        peers.forEach { peer -> wifiPeers[peer.deviceAddress] = peer }
        _discoveredPeers.value = peers.map { peer ->
            NearbyPeerDevice(
                id = peer.deviceAddress,
                name = peer.deviceName?.takeIf { it.isNotBlank() } ?: "Nearby Wi-Fi device",
                transport = NearbyTransportKind.WIFI_DIRECT,
            )
        }.sortedBy { it.name.lowercase() }
    }

    private suspend fun awaitWifiGroupCreated() = withTimeout(15_000L) {
        suspendCancellableCoroutine<Unit> { continuation ->
            discovery.createWifiDirectGroup(
                onCreated = { if (continuation.isActive) continuation.resume(Unit) },
                onFailure = { reason -> if (continuation.isActive) continuation.resumeWithException(
                    IllegalStateException("Wi-Fi Direct group creation failed ($reason)."),
                ) },
            )
        }
    }

    private suspend fun awaitWifiPeerConnection(peer: WifiP2pDevice) = withTimeout(25_000L) {
        suspendCancellableCoroutine<Unit> { continuation ->
            discovery.connectWifiDirectPeer(
                peer,
                onConnected = { if (continuation.isActive) continuation.resume(Unit) },
                onFailure = { reason -> if (continuation.isActive) continuation.resumeWithException(
                    IllegalStateException("Could not connect to Wi-Fi Direct peer ($reason)."),
                ) },
            )
        }
        while (true) {
            val info = suspendCancellableCoroutine<android.net.wifi.p2p.WifiP2pInfo> { continuation ->
                discovery.requestWifiDirectConnectionInfo { result ->
                    if (continuation.isActive) continuation.resume(result)
                }
            }
            if (info.groupFormed && info.groupOwnerAddress != null) return@withTimeout info
            delay(350L)
        }
        @Suppress("UNREACHABLE_CODE") error("Wi-Fi Direct connection timed out.")
    }

    private suspend fun cancelHostAccept() {
        // Close the blocking accept socket before joining its coroutine so
        // cancellation cannot hang while Bluetooth/Wi-Fi accept is blocked.
        runCatching { hostServer?.close() }
        hostServer = null
        discovery.stopBleAdvertising()
        hostAcceptJob?.cancelAndJoin()
        hostAcceptJob = null
        _pairingQr.value = null
    }

    fun bluetoothDiscoverableIntent(): android.content.Intent = discovery.bluetoothDiscoverableIntent(120)

    fun openWifiDirectServer(): ServerSocket = socketConnector.openWifiDirectServer()

    fun openBluetoothServer(serviceName: String = "GaGa Nearby"): BluetoothServerSocket =
        socketConnector.openBluetoothServer(serviceName)

    suspend fun connectWifiDirect(
        groupOwner: InetAddress, pairingSecret: ByteArray, conversationId: String,
        peerUserId: String,
    ): Result<Unit> = try {
        val socket = withContext(Dispatchers.IO) { socketConnector.connectWifiDirect(groupOwner) }
        attach(socket, pairingSecret, conversationId, peerUserId, "WIFI_DIRECT_TCP")
    } catch (cancelled: CancellationException) {
        pairingSecret.fill(0)
        throw cancelled
    } catch (failure: Exception) {
        pairingSecret.fill(0)
        Result.failure(failure)
    }

    suspend fun acceptWifiDirect(
        server: ServerSocket, pairingSecret: ByteArray, conversationId: String,
        peerUserId: String,
    ): Result<Unit> = try {
        val socket = withContext(Dispatchers.IO) { server.use { socketConnector.acceptWifiDirect(it) } }
        attach(socket, pairingSecret, conversationId, peerUserId, "WIFI_DIRECT_TCP")
    } catch (cancelled: CancellationException) {
        pairingSecret.fill(0)
        throw cancelled
    } catch (failure: Exception) {
        pairingSecret.fill(0)
        Result.failure(failure)
    }

    suspend fun connectBluetooth(
        device: BluetoothDevice, pairingSecret: ByteArray, conversationId: String,
        peerUserId: String,
    ): Result<Unit> = try {
        val socket = withContext(Dispatchers.IO) { socketConnector.connectBluetooth(device) }
        attachBluetooth(socket, pairingSecret, conversationId, peerUserId)
    } catch (cancelled: CancellationException) {
        pairingSecret.fill(0)
        throw cancelled
    } catch (failure: Exception) {
        pairingSecret.fill(0)
        Result.failure(failure)
    }

    suspend fun acceptBluetooth(
        server: BluetoothServerSocket, pairingSecret: ByteArray, conversationId: String,
        peerUserId: String,
    ): Result<Unit> = try {
        val socket = withContext(Dispatchers.IO) { server.use { socketConnector.acceptBluetooth(it) } }
        attachBluetooth(socket, pairingSecret, conversationId, peerUserId)
    } catch (cancelled: CancellationException) {
        pairingSecret.fill(0)
        throw cancelled
    } catch (failure: Exception) {
        pairingSecret.fill(0)
        Result.failure(failure)
    }

    /**
     * Attaches an already-connected socket and pauses at fingerprint confirmation.
     */
    suspend fun attach(
        socket: Socket,
        pairingSecret: ByteArray,
        conversationId: String,
        peerUserId: String,
        transport: String,
    ): Result<Unit> = attachStreams(
        input = socket.getInputStream(),
        output = socket.getOutputStream(),
        closeable = socket,
        pairingSecret = pairingSecret,
        conversationId = conversationId,
        peerUserId = peerUserId,
        transport = transport,
    )

    suspend fun attachBluetooth(
        socket: BluetoothSocket,
        pairingSecret: ByteArray,
        conversationId: String,
        peerUserId: String,
    ): Result<Unit> = attachStreams(
        input = socket.inputStream,
        output = socket.outputStream,
        closeable = socket,
        pairingSecret = pairingSecret,
        conversationId = conversationId,
        peerUserId = peerUserId,
        transport = "BLUETOOTH_RFCOMM",
    )

    private suspend fun attachStreams(
        input: InputStream,
        output: OutputStream,
        closeable: Closeable,
        pairingSecret: ByteArray,
        conversationId: String,
        peerUserId: String,
        transport: String,
    ): Result<Unit> = lock.withLock {
        try {
            val localUserId = authRepository.sessionFlow.value?.userId
            if (localUserId.isNullOrBlank() || peerUserId.isBlank() || localUserId == peerUserId) {
                closeable.close()
                return@withLock Result.failure(SecurityException("A valid signed-in account and peer are required."))
            }
            val members = conversationDao.getMembers(conversationId).map { it.userId }.toSet()
            if (localUserId !in members || peerUserId !in members) {
                closeable.close()
                return@withLock Result.failure(SecurityException("Both accounts must belong to this conversation."))
            }

            closeLocked()
            _state.value = NearbyTransportSessionState.Connecting(peerUserId, conversationId)
            val secure = withContext(Dispatchers.IO) {
                NearbySecureChannel(input, output, closeable, pairingSecret).also { it.handshake() }
            }
            val messageRelay = NearbyMessageRelay(
                channel = secure,
                localUserId = localUserId,
                pairedPeerUserId = peerUserId,
                isConversationAllowed = { it == conversationId },
            )
            channel = secure
            relay = messageRelay
            val scope = CoroutineScope(
                applicationScope.coroutineContext + SupervisorJob(applicationScope.coroutineContext[Job]),
            )
            sessionScope = scope
            val fingerprint = secure.sessionFingerprint
                ?: throw SecurityException("Secure session fingerprint was not created.")
            _state.value = NearbyTransportSessionState.AwaitingConfirmation(
                peerUserId = peerUserId,
                conversationId = conversationId,
                transport = transport,
                sessionFingerprint = fingerprint,
            )
            confirmationTimeoutJob = scope.launch {
                delay(60_000L)
                lock.withLock {
                    if (_state.value is NearbyTransportSessionState.AwaitingConfirmation && channel === secure) {
                        _state.value = NearbyTransportSessionState.Failed("Peer fingerprint confirmation timed out.")
                        relay = null
                        runCatching { channel?.close() }
                        channel = null
                        receiveJob = null
                        sessionScope?.cancel()
                        sessionScope = null
                        confirmationTimeoutJob = null
                    }
                }
            }
            Result.success(Unit)
        } catch (cancelled: CancellationException) {
            runCatching { closeable.close() }
            throw cancelled
        } catch (failure: Exception) {
            runCatching { closeable.close() }
            _state.value = NearbyTransportSessionState.Failed(
                failure.message?.take(180) ?: "Could not establish a secure nearby connection.",
            )
            Result.failure(failure)
        } finally {
            pairingSecret.fill(0)
        }
    }

    /** Starts receiving only after the user compares and confirms the shared fingerprint. */
    override suspend fun confirmPeerIdentity(): Result<Unit> = lock.withLock {
        val awaiting = _state.value as? NearbyTransportSessionState.AwaitingConfirmation
            ?: return@withLock Result.failure(IllegalStateException("No nearby peer is awaiting identity confirmation."))
        val activeRelay = relay
            ?: return@withLock Result.failure(IllegalStateException("Nearby secure channel is no longer active."))
        val activeChannel = channel
            ?: return@withLock Result.failure(IllegalStateException("Nearby secure channel is no longer active."))
        val scope = sessionScope
            ?: return@withLock Result.failure(IllegalStateException("Nearby session scope is unavailable."))
        confirmationTimeoutJob?.cancel()
        confirmationTimeoutJob = null
        _state.value = NearbyTransportSessionState.Connected(
            awaiting.peerUserId, awaiting.conversationId, awaiting.transport,
        )
        receiveJob = scope.launch(Dispatchers.IO) {
            try {
                while (true) {
                    val frame = activeChannel.receive()
                    val frameObject = Json.parseToJsonElement(frame.toString(Charsets.UTF_8)).jsonObject
                    when (frameObject["kind"]?.jsonPrimitive?.content) {
                        "MEDIA_ALBUM" -> receiveNearbyMediaAlbum(activeChannel, frame)
                        "MEDIA_ACK" -> {
                            val ack = NearbyMediaTransferCodec.decodeAck(frame)
                            pendingMediaAcks[ack.transferId]?.complete(ack)
                        }
                        "TEXT_ACK" -> {
                            val ack = NearbyMessageAckCodec.decode(frame)
                            pendingTextAcks[ack.clientMessageId]?.complete(ack)
                        }
                        else -> if (frameObject.containsKey("transferId")) {
                            receiveNearbyMedia(activeChannel, frame)
                        } else {
                            val envelope = activeRelay.decodeText(frame)
                            when (val result = activeRelay.persistText(envelope, messageRepository)) {
                                is AppResult.Success -> {
                                    activeChannel.send(
                                        NearbyMessageAckCodec.encode(
                                            NearbyMessageAck(clientMessageId = envelope.clientMessageId, accepted = true),
                                        ),
                                    )
                                }
                                is AppResult.Failure -> {
                                    activeChannel.send(
                                        NearbyMessageAckCodec.encode(
                                            NearbyMessageAck(
                                                clientMessageId = envelope.clientMessageId,
                                                accepted = false,
                                                reason = result.error.message?.take(NearbyMessageAck.MAX_REASON_CHARS)
                                                    ?: "The recipient could not save this message.",
                                            ),
                                        ),
                                    )
                                    throw SecurityException(result.error.message ?: "Incoming nearby message failed validation.")
                                }
                                AppResult.Loading -> {
                                    activeChannel.send(
                                        NearbyMessageAckCodec.encode(
                                            NearbyMessageAck(
                                                clientMessageId = envelope.clientMessageId,
                                                accepted = false,
                                                reason = "Message persistence did not complete.",
                                            ),
                                        ),
                                    )
                                    throw IllegalStateException("Nearby message persistence did not complete.")
                                }
                            }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                failPendingMediaAcks(failure)
                failPendingTextAcks(failure)
                if (relay === activeRelay) {
                    _state.value = NearbyTransportSessionState.Failed(
                        failure.message?.take(180) ?: "Nearby connection ended unexpectedly.",
                    )
                    relay = null
                    runCatching { channel?.close() }
                    channel = null
                    sessionScope?.cancel()
                    sessionScope = null
                    receiveJob = null
                }
            }
        }
        Result.success(Unit)
    }

    /** Sends an existing queued media message and waits for recipient persistence confirmation. */
    override suspend fun sendPendingMedia(message: Message): Result<String> {
        val receipt = CompletableDeferred<NearbyMediaTransferAck>()
        val transferId = UUID.randomUUID().toString()
        return try {
            val sendContext = lock.withLock {
                val active = _state.value as? NearbyTransportSessionState.Connected
                    ?: throw IllegalStateException("No authenticated nearby peer is connected.")
                if (message.conversationId != active.conversationId ||
                    message.senderId != authRepository.sessionFlow.value?.userId ||
                    message.type !in setOf(MessageType.IMAGE, MessageType.VIDEO, MessageType.AUDIO, MessageType.FILE) ||
                    message.status != MessageStatus.PENDING
                ) {
                    throw IllegalArgumentException(
                        "Only this account's pending media in the connected conversation can be relayed.",
                    )
                }
                val filePath = message.localMediaPath
                    ?: throw IllegalArgumentException("The pending media file is not available locally.")
                val contentType = message.mediaMime
                    ?: throw IllegalArgumentException("The pending media MIME type is missing.")
                val secureChannel = channel
                    ?: throw IllegalStateException("Nearby connection is no longer active.")
                if (pendingMediaAcks.putIfAbsent(transferId, receipt) != null) {
                    throw IllegalStateException("A nearby receipt is already pending for this transfer.")
                }
                PendingMediaSend(
                    channel = secureChannel,
                    peerUserId = active.peerUserId,
                    conversationId = active.conversationId,
                    localPath = filePath,
                    mimeType = contentType,
                )
            }
            val sent = sendMutex.withLock {
                withContext(Dispatchers.IO) {
                    NearbyMediaTransferSession(
                        channel = sendContext.channel,
                        localUserId = message.senderId,
                        pairedPeerUserId = sendContext.peerUserId,
                        allowedConversation = sendContext.conversationId,
                    ).sendFile(
                        file = File(sendContext.localPath),
                        mimeType = sendContext.mimeType,
                        clientMessageId = message.clientMessageId,
                        messageType = message.type.name,
                        caption = message.text,
                        durationMs = message.mediaDurationMs,
                        transferId = transferId,
                    )
                }
            }
            val ack = withTimeout(30_000L) { receipt.await() }
            require(
                ack.transferId == sent.transferId &&
                    ack.clientMessageId == sent.clientMessageId
            ) { "Nearby receipt does not match the sent attachment." }
            if (!ack.accepted) {
                throw IllegalStateException(ack.reason ?: "The recipient could not save this attachment.")
            }
            Result.success(sent.clientMessageId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        } finally {
            pendingMediaAcks.remove(transferId, receipt)
        }
    }

    override suspend fun sendPendingMediaAlbum(
        message: Message,
        sources: List<NearbyMediaAlbumSource>,
    ): Result<String> {
        val receipt = CompletableDeferred<NearbyMediaTransferAck>()
        var receiptTransferId: String? = null
        return try {
            val sendContext = lock.withLock {
                val active = _state.value as? NearbyTransportSessionState.Connected
                    ?: throw IllegalStateException("No authenticated nearby peer is connected.")
                require(message.conversationId == active.conversationId &&
                    message.senderId == authRepository.sessionFlow.value?.userId &&
                    message.type == MessageType.IMAGE &&
                    message.status == MessageStatus.PENDING) {
                    "Only this account's pending image album in the connected conversation can be relayed."
                }
                require(sources.size in 2..NearbyMediaAlbumManifest.MAX_ITEMS) {
                    "Nearby albums require between 2 and 20 images."
                }
                require(sources.all { it.localPath.isNotBlank() && it.mimeType.startsWith("image/", ignoreCase = true) }) {
                    "Nearby albums support image files only."
                }
                val secureChannel = channel
                    ?: throw IllegalStateException("Nearby connection is no longer active.")
                PendingMediaSend(secureChannel, active.peerUserId, active.conversationId, "", "")
            }
            val sent = sendMutex.withLock {
                withContext(Dispatchers.IO) {
                    NearbyMediaAlbumTransferSession(
                        channel = sendContext.channel,
                        localUserId = message.senderId,
                        pairedPeerUserId = sendContext.peerUserId,
                        allowedConversation = sendContext.conversationId,
                    ).sendAlbum(
                        sources = sources.map { NearbyMediaAlbumTransferSession.Source(File(it.localPath), it.mimeType) },
                        clientMessageId = message.clientMessageId,
                        caption = message.text,
                        sentAtEpochMillis = message.createdAtClient,
                        onManifestCreated = { manifest ->
                            val firstTransferId = manifest.items.first().transferId
                            check(pendingMediaAcks.putIfAbsent(firstTransferId, receipt) == null) {
                                "A nearby receipt is already pending for this album."
                            }
                            receiptTransferId = firstTransferId
                        },
                    )
                }
            }
            val ack = withTimeout(120_000L) { receipt.await() }
            require(ack.transferId == sent.items.first().transferId &&
                ack.clientMessageId == sent.clientMessageId) {
                "Nearby album receipt does not match the sent album."
            }
            if (!ack.accepted) throw IllegalStateException(
                ack.reason ?: "The recipient could not save this album.",
            )
            Result.success(sent.clientMessageId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        } finally {
            receiptTransferId?.let { pendingMediaAcks.remove(it, receipt) }
        }
    }

    private suspend fun receiveNearbyMedia(
        secureChannel: NearbySecureChannel,
        envelopeBytes: ByteArray,
    ) {
        val temporaryDirectory = File(context.filesDir, "nearby_media").apply {
            check(isDirectory || mkdirs()) { "Could not create private nearby media storage." }
        }
        val temporaryFile = File.createTempFile("incoming-", ".part", temporaryDirectory)
        var publishedFile: File? = null
        var receivedEnvelope: NearbyMediaTransferEnvelope? = null
        var persisted = false
        try {
            val output = FileOutputStream(temporaryFile)
            val received = output.use {
                NearbyMediaTransferSession(
                    channel = secureChannel,
                    localUserId = authRepository.sessionFlow.value?.userId
                        ?: throw SecurityException("Sign in is required to receive nearby media."),
                    pairedPeerUserId = (_state.value as? NearbyTransportSessionState.Connected)?.peerUserId
                        ?: throw SecurityException("Nearby peer is no longer connected."),
                    allowedConversation = (_state.value as? NearbyTransportSessionState.Connected)?.conversationId
                        ?: throw SecurityException("Nearby conversation is no longer connected."),
                ).receiveFile(it, (_state.value as NearbyTransportSessionState.Connected).conversationId, envelopeBytes)
            }
            receivedEnvelope = received.envelope
            val safeName = NearbyMediaTransferCodec.safeFileName(received.manifest.fileName)
            val finalFile = File(temporaryDirectory, "${received.envelope.transferId}-$safeName")
            check(temporaryFile.renameTo(finalFile)) { "Could not publish verified nearby media file." }
            publishedFile = finalFile
            val messageType = when (received.envelope.messageType) {
                "IMAGE" -> MessageType.IMAGE
                "VIDEO" -> MessageType.VIDEO
                "AUDIO" -> MessageType.AUDIO
                "FILE" -> MessageType.FILE
                else -> throw SecurityException("Unsupported nearby media message type.")
            }
            when (val result = messageRepository.acceptNearbyMedia(
                conversationId = received.envelope.conversationId,
                clientMessageId = received.envelope.clientMessageId,
                senderId = received.envelope.senderUserId,
                recipientId = received.envelope.recipientUserId,
                messageType = messageType,
                localMediaPath = finalFile.absolutePath,
                mime = received.manifest.mimeType,
                size = received.manifest.sizeBytes,
                caption = received.envelope.caption,
                durationMs = received.envelope.durationMs,
                sentAtEpochMillis = received.envelope.sentAtEpochMillis,
            )) {
                is AppResult.Success -> {
                    if (result.data.localMediaPath != finalFile.absolutePath) finalFile.delete()
                    persisted = true
                    secureChannel.send(
                        NearbyMediaTransferCodec.encodeAck(
                            NearbyMediaTransferAck(
                                transferId = received.envelope.transferId,
                                clientMessageId = received.envelope.clientMessageId,
                                accepted = true,
                            ),
                        ),
                    )
                }
                is AppResult.Failure -> throw SecurityException(
                    result.error.message ?: "Incoming nearby media could not be saved.",
                )
                AppResult.Loading -> throw IllegalStateException("Nearby media persistence did not complete.")
            }
        } catch (cancelled: CancellationException) {
            temporaryFile.delete()
            if (!persisted) publishedFile?.delete()
            throw cancelled
        } catch (failure: Exception) {
            val envelope = receivedEnvelope
            if (!persisted && envelope != null) {
                runCatching {
                    secureChannel.send(
                        NearbyMediaTransferCodec.encodeAck(
                            NearbyMediaTransferAck(
                                transferId = envelope.transferId,
                                clientMessageId = envelope.clientMessageId,
                                accepted = false,
                                reason = failure.message?.take(NearbyMediaTransferAck.MAX_REASON_CHARS)
                                    ?: "The recipient could not save this attachment.",
                            ),
                        ),
                    )
                }
            }
            temporaryFile.delete()
            if (!persisted) publishedFile?.delete()
            throw failure
        }
    }


    /**
     * Receives an image album into private temporary files, verifies every
     * item, then promotes the complete set and persists one timeline message.
     */
    private suspend fun receiveNearbyMediaAlbum(
        secureChannel: NearbySecureChannel,
        manifestBytes: ByteArray,
    ) {
        val localUserId = authRepository.sessionFlow.value?.userId
            ?: throw SecurityException("Sign in is required to receive nearby albums.")
        val connected = _state.value as? NearbyTransportSessionState.Connected
            ?: throw SecurityException("Nearby conversation is no longer connected.")
        val temporaryDirectory = File(context.filesDir, "nearby_media").apply {
            check(isDirectory || mkdirs()) { "Could not create private nearby media storage." }
        }
        val tempFiles = mutableListOf<File>()
        val outputStreams = mutableListOf<FileOutputStream>()
        val publishedFiles = mutableListOf<File>()
        var persisted = false
        var manifest: NearbyMediaAlbumManifest? = null
        try {
            val transfer = NearbyMediaAlbumTransferSession(
                channel = secureChannel,
                localUserId = localUserId,
                pairedPeerUserId = connected.peerUserId,
                allowedConversation = connected.conversationId,
            )
            val received = transfer.receiveAlbum(manifestBytes, connected.conversationId) { item ->
                val temporary = File.createTempFile("album-", ".part", temporaryDirectory)
                tempFiles += temporary
                FileOutputStream(temporary).also { outputStreams += it }
            }
            manifest = received.manifest
            outputStreams.forEach { it.fd.sync(); it.close() }
            outputStreams.clear()

            val stablePrefix = MessageDigest.getInstance("SHA-256")
                .digest("${received.manifest.conversationId}:${received.manifest.senderUserId}:${received.manifest.clientMessageId}".toByteArray(Charsets.UTF_8))
                .take(12).joinToString("") { "%02x".format(it) }
            val attachments = received.items.mapIndexed { index, receivedItem ->
                val item = receivedItem.item
                val temporary = tempFiles[index]
                val safeName = NearbyMediaTransferCodec.safeFileName(item.fileName)
                val finalFile = File(temporaryDirectory, "$stablePrefix-${item.position}-$safeName")
                if (finalFile.exists()) {
                    require(finalFile.isFile && finalFile.length() == item.sizeBytes &&
                        sha256File(finalFile) == item.sha256Hex) {
                        "A previously received album item conflicts with this retry."
                    }
                    temporary.delete()
                } else {
                    check(temporary.renameTo(finalFile)) {
                        "Could not publish a verified nearby album image."
                    }
                    publishedFiles += finalFile
                }
                NearbyMediaAttachment(
                    id = item.transferId,
                    position = item.position,
                    localPath = finalFile.absolutePath,
                    mime = item.mimeType,
                    sizeBytes = item.sizeBytes,
                    sha256 = item.sha256Hex,
                    createdAtEpochMillis = received.manifest.sentAtEpochMillis,
                )
            }
            require(received.manifest.recipientUserId == localUserId) {
                "Nearby album recipient does not match the signed-in account."
            }
            when (val result = messageRepository.acceptNearbyMediaAlbum(
                conversationId = received.manifest.conversationId,
                clientMessageId = received.manifest.clientMessageId,
                senderId = received.manifest.senderUserId,
                recipientId = received.manifest.recipientUserId,
                caption = received.manifest.caption,
                attachments = attachments,
                sentAtEpochMillis = received.manifest.sentAtEpochMillis,
            )) {
                is AppResult.Success -> {
                    persisted = true
                    secureChannel.send(
                        NearbyMediaTransferCodec.encodeAck(
                            NearbyMediaTransferAck(
                                transferId = received.manifest.items.first().transferId,
                                clientMessageId = received.manifest.clientMessageId,
                                accepted = true,
                            ),
                        ),
                    )
                }
                is AppResult.Failure -> throw SecurityException(
                    result.error.message ?: "Incoming nearby album could not be saved.",
                )
                AppResult.Loading -> throw IllegalStateException("Nearby album persistence did not complete.")
            }
        } catch (cancelled: CancellationException) {
            outputStreams.forEach { runCatching { it.close() } }
            tempFiles.forEach { it.delete() }
            if (!persisted) publishedFiles.forEach { it.delete() }
            throw cancelled
        } catch (failure: Exception) {
            outputStreams.forEach { runCatching { it.close() } }
            tempFiles.forEach { it.delete() }
            if (!persisted) publishedFiles.forEach { it.delete() }
            val decoded = manifest ?: runCatching { NearbyMediaAlbumCodec.decode(manifestBytes) }.getOrNull()
            if (!persisted && decoded != null) {
                runCatching {
                    secureChannel.send(
                        NearbyMediaTransferCodec.encodeAck(
                            NearbyMediaTransferAck(
                                transferId = decoded.items.first().transferId,
                                clientMessageId = decoded.clientMessageId,
                                accepted = false,
                                reason = failure.message?.take(NearbyMediaTransferAck.MAX_REASON_CHARS)
                                    ?: "The recipient could not save this album.",
                            ),
                        ),
                    )
                }
            }
            throw failure
        }
    }

    private fun sha256File(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count > 0) digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun failPendingMediaAcks(failure: Throwable) {
        pendingMediaAcks.values.forEach { it.completeExceptionally(failure) }
        pendingMediaAcks.clear()
    }

    /** Sends an existing queued text message and waits for recipient persistence confirmation. */
    override suspend fun sendPendingText(message: Message): Result<String> {
        val receipt = CompletableDeferred<NearbyMessageAck>()
        return try {
            val activeRelay = lock.withLock {
                val active = _state.value as? NearbyTransportSessionState.Connected
                    ?: throw IllegalStateException("No authenticated nearby peer is connected.")
                if (message.conversationId != active.conversationId ||
                    message.senderId != authRepository.sessionFlow.value?.userId ||
                    message.type != MessageType.TEXT || message.status != MessageStatus.PENDING
                ) {
                    throw IllegalArgumentException(
                        "Only this account's pending text messages in the connected conversation can be relayed.",
                    )
                }
                if (pendingTextAcks.putIfAbsent(message.clientMessageId, receipt) != null) {
                    throw IllegalStateException("A nearby receipt is already pending for this message.")
                }
                relay ?: throw IllegalStateException("Nearby connection is no longer active.")
            }
            val sent = sendMutex.withLock {
                withContext(Dispatchers.IO) { activeRelay.sendPendingText(message) }
            }
            val ack = withTimeout(15_000L) { receipt.await() }
            require(ack.clientMessageId == sent.clientMessageId) {
                "Nearby text receipt does not match the sent message."
            }
            if (!ack.accepted) {
                throw IllegalStateException(ack.reason ?: "The recipient could not save this message.")
            }
            Result.success(sent.clientMessageId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        } finally {
            pendingTextAcks.remove(message.clientMessageId, receipt)
        }
    }

    private fun failPendingTextAcks(failure: Throwable) {
        pendingTextAcks.values.forEach { it.completeExceptionally(failure) }
        pendingTextAcks.clear()
    }

    override suspend fun disconnect() {
        stopDiscovery()
        cancelHostAccept()
        pendingPairing?.secret?.fill(0)
        pendingPairing = null
        lock.withLock {
            closeLocked()
            _state.value = NearbyTransportSessionState.Disconnected
        }
    }

    private suspend fun closeLocked() {
        failPendingMediaAcks(IllegalStateException("Nearby session was closed before the attachment receipt arrived."))
        failPendingTextAcks(IllegalStateException("Nearby session was closed before the message receipt arrived."))
        confirmationTimeoutJob?.cancel()
        confirmationTimeoutJob = null
        // Socket reads are blocking and do not respond to coroutine cancellation.
        // Close the channel first so receiveJob unblocks before we join it.
        val activeChannel = channel
        channel = null
        runCatching { activeChannel?.close() }
        val job = receiveJob
        receiveJob = null
        job?.cancelAndJoin()
        sessionScope?.cancel()
        sessionScope = null
        relay = null
        if (_state.value !is NearbyTransportSessionState.Failed) {
            _state.value = NearbyTransportSessionState.Disconnected
        }
    }
}
