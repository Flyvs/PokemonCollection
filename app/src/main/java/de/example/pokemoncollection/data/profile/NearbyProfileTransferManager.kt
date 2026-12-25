package de.example.pokemoncollection.data.profile

import android.content.Context
import android.os.Build
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import com.google.gson.Gson
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import de.example.pokemoncollection.data.local.WishlistRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.util.concurrent.ConcurrentHashMap

private enum class TransferMode {
    SEND,
    RECEIVE
}

data class NearbyDevice(
    val endpointId: String,
    val name: String
)

data class NearbyTransferUiState(
    val isActive: Boolean = false,
    val isConnecting: Boolean = false,
    val isTransferring: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val discoveredDevices: List<NearbyDevice> = emptyList(),
    val connectedDeviceName: String? = null,
    val pendingEndpointId: String? = null,
    val authenticationDigits: String? = null,
    val importedItemName: String? = null,
    val importedItemType: String? = null,
    val progressPercent: Int? = null
)

/**
 * Nearby Connections transport for one profile or wishlist at a time.
 * Receiving always creates a new local item; it never merges into an existing one.
 */
class NearbyProfileTransferManager(
    context: Context,
    private val profileRepository: ProfileRepository,
    private val wishlistRepository: WishlistRepository
) {
    private val appContext = context.applicationContext
    private val serviceId = "${appContext.packageName}.pokemoncollection.profile-transfer"
    private val connectionsClient: ConnectionsClient = Nearby.getConnectionsClient(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _uiState = MutableStateFlow(NearbyTransferUiState())
    val uiState = _uiState.asStateFlow()

    private var mode: TransferMode? = null
    private var currentEndpointId: String? = null
    private var outgoingProfileId: String? = null
    private var outgoingWishlistId: String? = null
    private var outgoingFile: File? = null
    private val incomingPayloads = ConcurrentHashMap<Long, Payload>()

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            if (payload.type == Payload.Type.FILE) {
                incomingPayloads[payload.id] = payload
                _uiState.update {
                    it.copy(
                        isTransferring = true,
                        statusMessage = "Daten werden empfangen ...",
                        progressPercent = 0
                    )
                }
            }
        }

        override fun onPayloadTransferUpdate(
            endpointId: String,
            update: PayloadTransferUpdate
        ) {
            val percent = if (update.totalBytes > 0) {
                ((update.bytesTransferred * 100L) / update.totalBytes).toInt().coerceIn(0, 100)
            } else {
                null
            }

            if (update.status == PayloadTransferUpdate.Status.IN_PROGRESS) {
                _uiState.update { it.copy(progressPercent = percent) }
                return
            }

            if (update.status == PayloadTransferUpdate.Status.SUCCESS) {
                val incoming = incomingPayloads.remove(update.payloadId)
                if (incoming != null) {
                    scope.launch { importReceivedPayload(incoming) }
                } else {
                    _uiState.update {
                        it.copy(
                            isTransferring = false,
                            progressPercent = 100,
                            statusMessage = if (outgoingWishlistId != null) {
                                "Wunschliste erfolgreich gesendet."
                            } else {
                                "Profil erfolgreich gesendet."
                            }
                        )
                    }
                }
                return
            }

            if (update.status == PayloadTransferUpdate.Status.FAILURE ||
                update.status == PayloadTransferUpdate.Status.CANCELED
            ) {
                incomingPayloads.remove(update.payloadId)?.close()
                _uiState.update {
                    it.copy(
                        isTransferring = false,
                        errorMessage = "Die Übertragung wurde unterbrochen."
                    )
                }
            }
        }
    }

    private val connectionLifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(
            endpointId: String,
            connectionInfo: ConnectionInfo
        ) {
            currentEndpointId = endpointId
            _uiState.update {
                it.copy(
                    isConnecting = true,
                    connectedDeviceName = connectionInfo.endpointName,
                    pendingEndpointId = endpointId,
                    authenticationDigits = connectionInfo.authenticationDigits,
                    statusMessage = "Vergleiche den Sicherheitscode auf beiden Geräten."
                )
            }
        }

        override fun onConnectionResult(
            endpointId: String,
            result: ConnectionResolution
        ) {
            if (result.status.statusCode != ConnectionsStatusCodes.STATUS_OK) {
                _uiState.update {
                    it.copy(
                        isConnecting = false,
                        pendingEndpointId = null,
                        authenticationDigits = null,
                        errorMessage = "Die Verbindung wurde abgelehnt oder konnte nicht hergestellt werden."
                    )
                }
                return
            }

            currentEndpointId = endpointId
            connectionsClient.stopDiscovery()
            connectionsClient.stopAdvertising()
            _uiState.update {
                it.copy(
                    isActive = false,
                    isConnecting = false,
                    pendingEndpointId = null,
                    authenticationDigits = null,
                    connectedDeviceName = it.connectedDeviceName ?: "Anderes Gerät",
                    statusMessage = if (mode == TransferMode.SEND) {
                        if (outgoingWishlistId != null) {
                            "Verbindung hergestellt. Wunschliste wird gesendet ..."
                        } else {
                            "Verbindung hergestellt. Profil wird gesendet ..."
                        }
                    } else {
                        "Verbunden. Warte auf Profil oder Wunschliste ..."
                    }
                )
            }

            if (mode == TransferMode.SEND) {
                sendActiveItem(endpointId)
            }
        }

        override fun onDisconnected(endpointId: String) {
            if (currentEndpointId == endpointId) {
                currentEndpointId = null
                _uiState.update {
                    it.copy(
                        isConnecting = false,
                        isTransferring = false,
                        statusMessage = "Die Verbindung zum Gerät wurde getrennt."
                    )
                }
            }
        }
    }

    private val endpointDiscoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(
            endpointId: String,
            info: DiscoveredEndpointInfo
        ) {
            _uiState.update { current ->
                if (current.discoveredDevices.any { it.endpointId == endpointId }) {
                    current
                } else {
                    current.copy(
                        discoveredDevices = current.discoveredDevices + NearbyDevice(
                            endpointId = endpointId,
                            name = info.endpointName
                        ),
                        statusMessage = "Gerät gefunden. Tippe auf das Gerät, um die Verbindung herzustellen."
                    )
                }
            }
        }

        override fun onEndpointLost(endpointId: String) {
            _uiState.update { current ->
                current.copy(
                    discoveredDevices = current.discoveredDevices.filterNot {
                        it.endpointId == endpointId
                    }
                )
            }
        }
    }

    fun startSending(profileId: String) {
        startSendingInternal(profileId = profileId, wishlistId = null)
    }

    fun startSendingWishlist(wishlistId: String) {
        startSendingInternal(profileId = null, wishlistId = wishlistId)
    }

    private fun startSendingInternal(profileId: String?, wishlistId: String?) {
        resetState()
        mode = TransferMode.SEND
        outgoingProfileId = profileId
        outgoingWishlistId = wishlistId

        connectionsClient.startDiscovery(
            serviceId,
            endpointDiscoveryCallback,
            DiscoveryOptions.Builder()
                .setStrategy(STRATEGY)
                .build()
        ).addOnSuccessListener {
            _uiState.update {
                it.copy(
                    isActive = true,
                    statusMessage = if (wishlistId != null) {
                        "Suche nach Geräten, die eine Wunschliste empfangen möchten ..."
                    } else {
                        "Suche nach Geräten, die ein Profil empfangen möchten ..."
                    }
                )
            }
        }.addOnFailureListener { exception ->
            showError("Gerätesuche fehlgeschlagen: ${exception.localizedMessage ?: "Unbekannter Fehler"}")
        }
    }

    fun startReceiving() {
        resetState()
        mode = TransferMode.RECEIVE

        connectionsClient.startAdvertising(
            Build.MODEL.ifBlank { "Pkmn Scanner" },
            serviceId,
            connectionLifecycleCallback,
            AdvertisingOptions.Builder()
                .setStrategy(STRATEGY)
                .build()
        ).addOnSuccessListener {
            _uiState.update {
                it.copy(
                    isActive = true,
                    statusMessage = "Dieses Gerät ist sichtbar. Warte auf eine Verbindung ..."
                )
            }
        }.addOnFailureListener { exception ->
            showError("Empfang konnte nicht gestartet werden: ${exception.localizedMessage ?: "Unbekannter Fehler"}")
        }
    }

    fun connectToDevice(endpointId: String) {
        if (mode != TransferMode.SEND) return
        val deviceName = _uiState.value.discoveredDevices
            .firstOrNull { it.endpointId == endpointId }
            ?.name
            ?: "Anderes Gerät"

        _uiState.update {
            it.copy(
                isConnecting = true,
                statusMessage = "Verbindung mit $deviceName wird angefragt ..."
            )
        }

        connectionsClient.requestConnection(
            Build.MODEL.ifBlank { "Pkmn Scanner" },
            endpointId,
            connectionLifecycleCallback
        ).addOnFailureListener { exception ->
            _uiState.update {
                it.copy(
                    isConnecting = false,
                    errorMessage = "Verbindungsanfrage fehlgeschlagen: ${exception.localizedMessage ?: "Unbekannter Fehler"}"
                )
            }
        }
    }

    fun acceptPendingConnection() {
        val endpointId = _uiState.value.pendingEndpointId ?: return
        connectionsClient.acceptConnection(endpointId, payloadCallback)
            .addOnSuccessListener {
                _uiState.update {
                    it.copy(
                        pendingEndpointId = null,
                        authenticationDigits = null,
                        statusMessage = "Bestätigt. Warte auf die Bestätigung des anderen Geräts ..."
                    )
                }
            }
            .addOnFailureListener { exception ->
                showError("Verbindung konnte nicht angenommen werden: ${exception.localizedMessage ?: "Unbekannter Fehler"}")
            }
    }

    fun rejectPendingConnection() {
        val endpointId = _uiState.value.pendingEndpointId ?: return
        connectionsClient.rejectConnection(endpointId)
        _uiState.update {
            it.copy(
                pendingEndpointId = null,
                authenticationDigits = null,
                isConnecting = false,
                errorMessage = "Verbindungsanfrage abgelehnt."
            )
        }
    }

    fun stop() {
        connectionsClient.stopAdvertising()
        connectionsClient.stopDiscovery()
        connectionsClient.stopAllEndpoints()
        incomingPayloads.values.forEach { it.close() }
        incomingPayloads.clear()
        outgoingFile?.delete()
        outgoingFile = null
        outgoingProfileId = null
        outgoingWishlistId = null
        currentEndpointId = null
        mode = null
        _uiState.value = NearbyTransferUiState(statusMessage = "Übertragung beendet.")
    }

    private fun resetState() {
        connectionsClient.stopAdvertising()
        connectionsClient.stopDiscovery()
        connectionsClient.stopAllEndpoints()
        incomingPayloads.values.forEach { it.close() }
        incomingPayloads.clear()
        outgoingFile?.delete()
        outgoingFile = null
        outgoingProfileId = null
        outgoingWishlistId = null
        currentEndpointId = null
        _uiState.value = NearbyTransferUiState()
    }

    private fun sendActiveItem(endpointId: String) {
        val profileId = outgoingProfileId
        val wishlistId = outgoingWishlistId
        if (profileId == null && wishlistId == null) {
            showError("Es wurden keine Daten zum Senden ausgewählt.")
            return
        }

        scope.launch {
            try {
                val (json, displayName, filePrefix, extension, itemType) = if (wishlistId != null) {
                    val (wishlist, entries) = wishlistRepository.exportWishlist(wishlistId)
                    val packageData = WishlistTransferPackage(
                        wishlistName = wishlist.name,
                        entries = entries
                    )
                    TransferFileData(
                        json = Gson().toJson(packageData),
                        displayName = wishlist.name,
                        filePrefix = "wishlist",
                        extension = "pkmnwishlist",
                        itemType = "Wunschliste"
                    )
                } else {
                    val packageData = profileRepository.exportProfile(requireNotNull(profileId))
                    TransferFileData(
                        json = Gson().toJson(packageData),
                        displayName = packageData.profileName,
                        filePrefix = "profile",
                        extension = "pkmnprofile",
                        itemType = "Profil"
                    )
                }
                val file = File(
                    appContext.cacheDir,
                    "$filePrefix-${System.currentTimeMillis()}.$extension"
                )
                file.writeText(json, Charsets.UTF_8)
                outgoingFile = file

                val payload = Payload.fromFile(file)
                payload.setFileName(file.name)
                payload.setSensitive(true)
                withContext(Dispatchers.Main) {
                    _uiState.update {
                        it.copy(
                            isTransferring = true,
                            statusMessage = "$itemType '$displayName' wird gesendet ...",
                            progressPercent = 0
                        )
                    }
                }

                connectionsClient.sendPayload(endpointId, payload)
                    .addOnFailureListener { exception ->
                        showError("$itemType konnte nicht gesendet werden: ${exception.localizedMessage ?: "Unbekannter Fehler"}")
                    }
            } catch (exception: Exception) {
                showError("Daten konnten nicht vorbereitet werden: ${exception.localizedMessage ?: "Unbekannter Fehler"}")
            }
        }
    }

    private data class TransferFileData(
        val json: String,
        val displayName: String,
        val filePrefix: String,
        val extension: String,
        val itemType: String
    )

    private suspend fun importReceivedPayload(payload: Payload) {
        val tempFile = File(
            appContext.cacheDir,
            "received-${System.currentTimeMillis()}.pkmntransfer"
        )

        try {
            val filePayload = requireNotNull(payload.asFile()) {
                "Der empfangene Payload enthält keine Datei."
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val uri = requireNotNull(filePayload.asUri()) {
                    "Für die empfangene Datei wurde keine URI bereitgestellt."
                }
                val inputStream = requireNotNull(appContext.contentResolver.openInputStream(uri)) {
                    "Die empfangene Datei konnte nicht geöffnet werden."
                }
                inputStream.use { input ->
                    tempFile.outputStream().use { output -> input.copyTo(output) }
                }
                appContext.contentResolver.delete(uri, null, null)
            } else {
                val receivedFile = requireNotNull(filePayload.asJavaFile()) {
                    "Die empfangene Datei ist nicht verfügbar."
                }
                receivedFile.inputStream().use { input ->
                    tempFile.outputStream().use { output -> input.copyTo(output) }
                }
                receivedFile.delete()
            }

            val importResult = withContext(Dispatchers.IO) {
                val json = JsonParser.parseString(tempFile.readText(Charsets.UTF_8))
                require(json.isJsonObject) { "Die Datei ist leer oder ungültig." }
                val format = json.asJsonObject.get("format")?.asString
                when (format) {
                    ProfileTransferPackage.FORMAT -> {
                        val transferPackage = Gson().fromJson(json, ProfileTransferPackage::class.java)
                            ?: throw IllegalArgumentException("Die Profil-Datei ist ungültig.")
                        val imported = profileRepository.importProfile(transferPackage)
                        imported.name to "Profil"
                    }
                    WishlistTransferPackage.FORMAT -> {
                        val transferPackage = Gson().fromJson(json, WishlistTransferPackage::class.java)
                            ?: throw IllegalArgumentException("Die Wunschlisten-Datei ist ungültig.")
                        val imported = wishlistRepository.importWishlist(transferPackage)
                        imported.name to "Wunschliste"
                    }
                    else -> throw IllegalArgumentException("Das Dateiformat wird nicht unterstützt.")
                }
            }

            withContext(Dispatchers.Main) {
                _uiState.update {
                    it.copy(
                        isTransferring = false,
                        progressPercent = 100,
                        importedItemName = importResult.first,
                        importedItemType = importResult.second,
                        statusMessage = "${importResult.second} '${importResult.first}' wurde importiert."
                    )
                }
            }
        } catch (exception: Exception) {
            withContext(Dispatchers.Main) {
                showError(
                    "Die empfangenen Daten konnten nicht importiert werden: " +
                        (exception.localizedMessage ?: "Unbekannter Fehler")
                )
            }
        } finally {
            payload.close()
            tempFile.delete()
        }
    }

    private fun showError(message: String) {
        _uiState.update {
            it.copy(
                isActive = false,
                isConnecting = false,
                isTransferring = false,
                errorMessage = message
            )
        }
    }

    companion object {
        private val STRATEGY = Strategy.P2P_POINT_TO_POINT
    }
}
