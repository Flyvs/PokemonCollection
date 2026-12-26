package de.example.pokemoncollection.ui.profiles

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.example.pokemoncollection.PokemonCollectionApplication
import de.example.pokemoncollection.data.local.ProfileSummary
import de.example.pokemoncollection.data.profile.NearbyProfileTransferManager
import de.example.pokemoncollection.data.profile.NearbyTransferUiState
import de.example.pokemoncollection.ui.common.AppFeedback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProfilesUiState(
    val profiles: List<ProfileSummary> = emptyList(),
    val activeProfileId: String = "",
    val isLoading: Boolean = true,
    val message: String? = null,
    val messageIsError: Boolean = false
)

class ProfilesViewModel(application: Application) : AndroidViewModel(application) {

    private val pokemonApplication = application as PokemonCollectionApplication
    private val profileRepository = pokemonApplication.profileRepository
    private val wishlistRepository = pokemonApplication.wishlistRepository
    private val nearbyManager = NearbyProfileTransferManager(
        application,
        profileRepository,
        wishlistRepository
    )

    private val _operationMessage = MutableStateFlow<Pair<String?, Boolean>>(null to false)

    val uiState: StateFlow<ProfilesUiState> = combine(
        profileRepository.profiles,
        profileRepository.activeProfileId,
        _operationMessage
    ) { profiles, activeProfileId, message ->
        ProfilesUiState(
            profiles = profiles,
            activeProfileId = activeProfileId,
            isLoading = false,
            message = message.first,
            messageIsError = message.second
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ProfilesUiState()
    )

    val nearbyState = nearbyManager.uiState

    init {
        viewModelScope.launch {
            var previousWasSuccessful = false
            nearbyManager.uiState.collect { state ->
                val isSuccessful = state.importedItemName != null ||
                    state.statusMessage?.contains("erfolgreich gesendet.", ignoreCase = true) == true ||
                    state.statusMessage?.contains("wurde importiert.", ignoreCase = true) == true

                if (isSuccessful && !previousWasSuccessful) {
                    AppFeedback.showSuccess()
                }
                previousWasSuccessful = isSuccessful
            }
        }
    }

    fun createProfile(name: String) = runProfileOperation {
        profileRepository.createProfile(name)
        Unit
    }

    fun renameProfile(profileId: String, name: String) =
        runProfileOperation {
            profileRepository.renameProfile(profileId, name)
        }

    fun activateProfile(
        profileId: String,
        onSuccess: () -> Unit = {}
    ) {
        runProfileOperation(onSuccess = onSuccess, showSuccessFeedback = false) {
            profileRepository.setActiveProfile(profileId)
        }
    }

    fun deleteProfile(
        profileId: String,
        onSuccess: () -> Unit = {}
    ) {
        runProfileOperation(onSuccess = onSuccess) {
            profileRepository.deleteProfile(profileId)
        }
    }

    private fun runProfileOperation(
        onSuccess: () -> Unit = {},
        showSuccessFeedback: Boolean = true,
        operation: suspend () -> Unit
    ) {
        viewModelScope.launch {
            try {
                operation()
                _operationMessage.value = null to false
                if (showSuccessFeedback) AppFeedback.showSuccess()
                onSuccess()
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _operationMessage.value =
                    (exception.localizedMessage ?: "Die Profilaktion ist fehlgeschlagen.") to true
            }
        }
    }

    fun startSending(profileId: String) {
        _operationMessage.value = null to false
        nearbyManager.startSending(profileId)
    }

    fun startSendingWishlist(wishlistId: String) {
        _operationMessage.value = null to false
        nearbyManager.startSendingWishlist(wishlistId)
    }

    fun startReceiving() {
        _operationMessage.value = null to false
        nearbyManager.startReceiving()
    }

    fun connectToDevice(endpointId: String) {
        nearbyManager.connectToDevice(endpointId)
    }

    fun acceptNearbyConnection() {
        nearbyManager.acceptPendingConnection()
    }

    fun rejectNearbyConnection() {
        nearbyManager.rejectPendingConnection()
    }

    fun stopNearbyTransfer() {
        nearbyManager.stop()
    }

    fun clearMessage() {
        _operationMessage.update { null to false }
    }

    override fun onCleared() {
        nearbyManager.stop()
        super.onCleared()
    }
}
