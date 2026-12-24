package com.cefit.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import com.ce.kit.share.CodeCard
import com.ce.kit.share.JoinCard
import com.ce.kit.share.R as KitShare
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.GlassDialog
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.settings.SettingsCard
import com.cefit.app.R
import com.cefit.app.share.Role
import com.cefit.app.share.ShareProblem
import kotlinx.coroutines.launch

/** "Other devices": one writes, the others only show what it has. */
@Composable
fun SharePage(c: Now, askStop: () -> Unit) {
    when (c.share.role) {
        Role.ALONE -> Alone(c)
        Role.WRITES -> Writes(c, askStop)
        Role.READS -> Reads(c, askStop)
    }
    Foot(stringResource(KitShare.string.kit_share_private))
}

@Composable
private fun Problem(c: Now) {
    val text = when (c.share.problem) {
        ShareProblem.CONNECTION -> KitShare.string.kit_share_offline
        ShareProblem.GONE -> R.string.share_gone
        ShareProblem.KEY -> KitShare.string.kit_share_no_key
        null -> return
    }
    Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Alone(c: Now) {
    val share = c.app.share
    var wrong by remember { mutableStateOf(false) }
    val enabled = !c.share.busy && share.possible
    SettingsCard {
        Text(stringResource(R.string.share_write_title), style = MaterialTheme.typography.titleMedium)
        Quiet(stringResource(R.string.share_write_body))
        AccentButton(stringResource(R.string.share_write), { c.app.scope.launch { share.write() } }, enabled = enabled)
    }
    // The app's own scope: it goes on if the page is left meanwhile.
    JoinCard(stringResource(R.string.share_read_title), stringResource(R.string.share_read_body), enabled, wrong) { code -> c.app.scope.launch { wrong = !share.read(code) } }
    if (c.share.busy) Quiet(stringResource(R.string.data_reading)) else Problem(c)
}

@Composable
private fun Writes(c: Now, askStop: () -> Unit) {
    val say = rememberSay()
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf<String?>(null) }
    val background = remember(c.sync) { c.app.health.background() }
    val permission = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { c.app.scope.launch { c.app.refresh() } }
    SettingsCard {
        Text(stringResource(R.string.share_writes), style = MaterialTheme.typography.titleMedium)
        Quiet(when {
            c.share.busy -> stringResource(R.string.share_sending)
            c.share.lastAt > 0 -> stringResource(R.string.share_sent, say.near(c.share.lastAt.day(), c.today), say.time(c.share.lastAt))
            else -> stringResource(R.string.share_writes_body)
        })
        Problem(c)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (code == null) AccentButton(stringResource(R.string.share_add), { scope.launch { code = c.app.share.code() } })
            SoftButton(stringResource(R.string.share_send_now), { if (!c.share.busy) c.app.scope.launch { c.app.refresh() } })
            SoftButton(stringResource(R.string.share_stop), askStop)
        }
    }
    code?.let { CodeCard(it, stringResource(R.string.share_scan_how)) { code = null } }
    if (background != null && c.sync.connected && !c.sync.background) SettingsCard {
        Text(stringResource(R.string.share_closed_title), style = MaterialTheme.typography.titleMedium)
        Quiet(stringResource(R.string.share_closed_body))
        AccentButton(stringResource(R.string.share_allow), { permission.launch(setOf(background)) })
    }
}

@Composable
private fun Reads(c: Now, askStop: () -> Unit) {
    val say = rememberSay()
    SettingsCard {
        Text(stringResource(R.string.share_reads, c.share.from ?: "…"), style = MaterialTheme.typography.titleMedium)
        Quiet(when {
            c.share.busy -> stringResource(R.string.data_reading)
            c.share.sentAt > 0 -> stringResource(R.string.share_from_when, say.near(c.share.sentAt.day(), c.today), say.time(c.share.sentAt))
            else -> stringResource(R.string.share_reads_body)
        })
        if (c.share.sentAt > 0) Quiet(stringResource(R.string.share_reads_body))
        Problem(c)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftButton(stringResource(R.string.data_read_now), { if (!c.share.busy) c.app.scope.launch { c.app.share.sync() } })
            SoftButton(stringResource(R.string.share_leave), askStop)
        }
    }
}

@Composable
fun StopSharingDialog(c: Now, open: Boolean, close: () -> Unit) {
    // It keeps its words while it leaves, when the role has already changed.
    val writes = remember(open) { c.share.role == Role.WRITES }
    GlassDialog(
        open, stringResource(if (writes) R.string.share_stop else R.string.share_leave), stringResource(if (writes) R.string.share_stop_body else R.string.share_leave_body),
        stringResource(if (writes) R.string.share_stop else R.string.share_leave), { close(); c.app.scope.launch { c.app.share.stop() } }, close, destructive = writes,
    )
}
