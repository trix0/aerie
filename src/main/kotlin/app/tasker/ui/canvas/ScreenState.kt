package app.tasker.ui.canvas

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import app.tasker.sessions.application.SessionHandle
import app.tasker.sessions.domain.ScreenSnapshot
import kotlinx.coroutines.flow.MutableStateFlow

private val noScreen = MutableStateFlow(ScreenSnapshot.empty())

/** What the open terminal shows: the live screen, or its history while scrolled up. */
@Composable
fun rememberView(handle: SessionHandle?): State<ScreenSnapshot> = (handle?.view ?: noScreen).collectAsState()

/** The live screen of a session, or an empty screen if it has no session (yet). */
@Composable
fun rememberScreen(handle: SessionHandle?): State<ScreenSnapshot> = (handle?.screen ?: noScreen).collectAsState()
