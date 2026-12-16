package moe.rukamori.archivetune.together

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import moe.rukamori.archivetune.playback.PlayerConnection
import javax.inject.Inject

@HiltViewModel
class OuvirJuntosViewModel @Inject constructor(
    private val session: OuvirJuntosSession,
) : ViewModel() {
    val state = session.state

    fun attachPlayer(connection: PlayerConnection?) = session.attachPlayer(connection)

    fun refreshLoginState() = session.refreshLoginState()

    fun createRoom() = session.createRoom()

    fun joinRoom(code: String) = session.joinRoom(code)

    fun leave() = session.leave()

    fun dismissNotice() = session.dismissNotice()
}
