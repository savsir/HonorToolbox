package com.savsir.honortoolbox.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.savsir.honortoolbox.R
import com.savsir.honortoolbox.core.ShellResult
import com.savsir.honortoolbox.str
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * Snackbar messages sent from a ViewModel. They are buffered, so a message sent while the screen
 * is being recreated is shown once it is back.
 */
class UiMessages {
    private val channel = Channel<String>(Channel.BUFFERED)
    val flow = channel.receiveAsFlow()

    fun send(text: String) {
        channel.trySend(text)
    }

    /** "Done" or the command's error, whichever applies. */
    fun result(r: ShellResult, success: String = str(R.string.common_applied)) = send(resultText(r, success))
}

/** The snackbar text for a command result: [success], or the command's error. */
fun resultText(r: ShellResult, success: String): String =
    if (r.isSuccess) success
    else str(R.string.common_error, r.output.ifBlank { str(R.string.common_exit_code, r.exitCode) }.take(160))

/** Shows [messages] in the app's snackbar while this screen is on screen. */
@Composable
fun ShowMessages(messages: UiMessages) {
    val messenger = LocalMessenger.current
    LaunchedEffect(messages) { messages.flow.collect { messenger.show(it) } }
}
