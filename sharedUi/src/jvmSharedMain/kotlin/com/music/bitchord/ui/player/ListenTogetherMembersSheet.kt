package com.music.bitchord.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.sharedui.resources.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.music.bitchord.data.listentogether.JamInvite
import com.music.bitchord.data.listentogether.ListenTogether
import com.music.bitchord.data.listentogether.PartyMember
import com.music.bitchord.data.listentogether.PartySongRequest
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import dev.chrisbanes.haze.HazeState

/**
 * Who's in the party right now, from the same button that used to drop
 * straight into Settings.
 *
 * A [PlayerDrawer] rather than the settings page itself: the settings page
 * (party size, server, activity log) is a lot to land on for a listener who
 * only wanted to see who else is here. [onManage] is the escape hatch to that
 * page for the host actions this drawer doesn't have room for — resizing the
 * party, switching servers, leaving.
 */
@Composable
internal fun ListenTogetherMembersSheet(
    hazeState: HazeState,
    onDismiss: () -> Unit,
    onManage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by PlayerPlatform.host.party.collectAsStateWithLifecycle()

    PlayerDrawer(
        hazeState = hazeState,
        title = stringResource(Res.string.listen_together),
        onDismiss = onDismiss,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            state.members.forEach { member ->
                MemberDrawerRow(member = member, isYou = member.memberId == state.you?.memberId)
            }
        }

        if (state.code != null) {
            Spacer(Modifier.height(10.dp))
            RoomCodeBanner(code = state.code!!)
        }

        val isHost = state.you?.isHost == true
        if (isHost && state.pendingRequests.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "Pending Song Requests (${state.pendingRequests.size})",
                style = MaterialTheme.typography.titleSmall,
                color = Color.White.copy(alpha = 0.85f),
            )
            Spacer(Modifier.height(6.dp))
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                state.pendingRequests.forEach { req ->
                    PendingRequestRow(
                        request = req,
                        onApprove = { ListenTogether.approveRequest(req.id) },
                        onReject = { ListenTogether.rejectRequest(req.id) },
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        ManageRow(code = state.code, onClick = onManage)
    }
}

/** One member. The playing style mirrors [OutputRow] — a lit row for the one that's you. */
@Composable
private fun MemberDrawerRow(member: PartyMember, isYou: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ROW_SHAPE)
            .background(Color.White.copy(alpha = if (isYou) 0.10f else 0.05f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            if (member.avatarUrl != null) {
                AsyncImage(
                    model = member.avatarUrl,
                    contentDescription = null,
                    modifier = Modifier.size(40.dp).clip(CircleShape),
                )
            } else {
                Text(
                    text = member.displayName.take(1).uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = member.displayName,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (isYou) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = Color.White.copy(alpha = if (isYou) 1f else 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // "Away" rather than "offline": the slot is still theirs, and the
            // server holds it through a grace period precisely so a tunnel or
            // a locked screen does not read to everyone else as leaving.
            val subtitle = when {
                isYou && member.isHost -> stringResource(Res.string.listen_together_host)
                isYou -> stringResource(Res.string.listen_together_you)
                !member.connected -> stringResource(Res.string.listen_together_away)
                member.isHost -> stringResource(Res.string.listen_together_host)
                else -> null
            }
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.55f),
                )
            }
        }
    }
}

/** Drills into the full Listen Together settings page — party size, server, leaving. */
@Composable
private fun ManageRow(code: String?, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ROW_SHAPE)
            .background(Color.White.copy(alpha = 0.05f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                haptics.play(Haptic.Select)
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = stringResource(Res.string.listen_together_manage),
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (code != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(Res.string.listen_together_in_party, code),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.35f),
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun RoomCodeBanner(code: String) {
    val inviteLink = remember(code) { JamInvite.url(code) }
    val qrMatrix = remember(inviteLink) { buildQrMatrix(inviteLink) }
    val clipboard = LocalClipboardManager.current
    val haptics = rememberHaptics()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ROW_SHAPE)
            .background(Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "OA Jukebox Room Code",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.6f),
            )
            Text(
                text = code.uppercase(),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = inviteLink,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Copy Invite Link",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                modifier = Modifier
                    .clip(ROW_SHAPE)
                    .background(Color.White.copy(alpha = 0.14f))
                    .clickable {
                        haptics.play(Haptic.Select)
                        clipboard.setText(AnnotatedString(inviteLink))
                        PlayerPlatform.host.showMessage("Invite link copied: ${code.uppercase()}")
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .size(104.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White)
                .padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxWidth().height(88.dp)) {
                val n = qrMatrix.size
                if (n > 0) {
                    val cell = minOf(size.width, size.height) / n
                    val offsetX = (size.width - cell * n) / 2f
                    val offsetY = (size.height - cell * n) / 2f
                    for (r in 0 until n) {
                        for (c in 0 until n) {
                            if (qrMatrix[r][c]) {
                                drawRect(
                                    color = Color.Black,
                                    topLeft = Offset(offsetX + c * cell, offsetY + r * cell),
                                    size = Size(cell + 0.35f, cell + 0.35f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun buildQrMatrix(payload: String): Array<BooleanArray> {
    // ISO/IEC 18004 QR Code Version 3 (29x29), Error Correction Level L, Byte Mode (capacity 53 bytes)
    val size = 29
    val grid = Array(size) { BooleanArray(size) }
    val reserved = Array(size) { BooleanArray(size) }

    fun drawFinder(top: Int, left: Int) {
        for (r in -1..7) {
            for (c in -1..7) {
                val rr = top + r
                val cc = left + c
                if (rr in 0 until size && cc in 0 until size) {
                    val onBorder = r == 0 || r == 6 || c == 0 || c == 6
                    val onCenter = r in 2..4 && c in 2..4
                    grid[rr][cc] = onBorder || onCenter
                    reserved[rr][cc] = true
                }
            }
        }
    }

    drawFinder(0, 0)
    drawFinder(0, size - 7)
    drawFinder(size - 7, 0)

    // Alignment pattern at (22, 22) for Version 3
    val align = 22
    for (r in -2..2) {
        for (c in -2..2) {
            val rr = align + r
            val cc = align + c
            val edge = kotlin.math.abs(r) == 2 || kotlin.math.abs(c) == 2
            val center = r == 0 && c == 0
            grid[rr][cc] = edge || center
            reserved[rr][cc] = true
        }
    }

    // Timing patterns
    for (i in 8 until size - 8) {
        val bit = i % 2 == 0
        grid[6][i] = bit
        reserved[6][i] = true
        grid[i][6] = bit
        reserved[i][6] = true
    }

    // Dark module at (4 * version + 9, 8) = (21, 8)
    grid[21][8] = true
    reserved[21][8] = true

    // Reserve format info cells around finders
    val formatCoords = listOf(
        Pair(8, 0), Pair(8, 1), Pair(8, 2), Pair(8, 3), Pair(8, 4), Pair(8, 5), Pair(8, 7), Pair(8, 8),
        Pair(7, 8), Pair(5, 8), Pair(4, 8), Pair(3, 8), Pair(2, 8), Pair(1, 8), Pair(0, 8),
        Pair(size - 1, 8), Pair(size - 2, 8), Pair(size - 3, 8), Pair(size - 4, 8), Pair(size - 5, 8), Pair(size - 6, 8), Pair(size - 7, 8),
        Pair(8, size - 8), Pair(8, size - 7), Pair(8, size - 6), Pair(8, size - 5), Pair(8, size - 4), Pair(8, size - 3), Pair(8, size - 2), Pair(8, size - 1),
    )
    for ((r, c) in formatCoords) {
        reserved[r][c] = true
    }

    // GF(256) arithmetic with primitive polynomial x^8 + x^4 + x^3 + x^2 + 1 (0x11D)
    val exp = IntArray(512)
    val log = IntArray(256)
    var x = 1
    for (i in 0 until 255) {
        exp[i] = x
        log[x] = i
        x = x shl 1
        if ((x and 0x100) != 0) {
            x = x xor 0x11D
        }
    }
    for (i in 255 until 512) {
        exp[i] = exp[i - 255]
    }

    fun gfMul(a: Int, b: Int): Int = if (a == 0 || b == 0) 0 else exp[log[a] + log[b]]

    fun rsRemainder(data: IntArray, eccLen: Int): IntArray {
        val gen = IntArray(eccLen + 1)
        gen[0] = 1
        for (i in 0 until eccLen) {
            val factor = exp[i]
            for (j in i + 1 downTo 1) {
                gen[j] = gen[j] xor gfMul(gen[j - 1], factor)
            }
        }
        val rem = IntArray(eccLen)
        for (byteVal in data) {
            val lead = byteVal xor rem[0]
            for (i in 0 until eccLen - 1) {
                rem[i] = rem[i + 1] xor gfMul(gen[i + 1], lead)
            }
            rem[eccLen - 1] = gfMul(gen[eccLen], lead)
        }
        return rem
    }

    // Encode payload in Byte Mode (0100) + 8-bit char count for Version 3-L (55 data codewords, 15 ECC codewords)
    val rawBytes = payload.encodeToByteArray().take(53)
    val bitList = ArrayList<Int>(55 * 8)

    fun pushBits(value: Int, count: Int) {
        for (i in count - 1 downTo 0) {
            bitList.add((value ushr i) and 1)
        }
    }

    pushBits(0b0100, 4)
    pushBits(rawBytes.size, 8)
    for (b in rawBytes) {
        pushBits(b.toInt() and 0xFF, 8)
    }
    pushBits(0, minOf(4, 55 * 8 - bitList.size))
    while (bitList.size % 8 != 0) {
        bitList.add(0)
    }
    val padBytes = listOf(0xEC, 0x11)
    var padIdx = 0
    while (bitList.size < 55 * 8) {
        pushBits(padBytes[padIdx % 2], 8)
        padIdx++
    }

    val dataCodewords = IntArray(55) { i ->
        var v = 0
        for (b in 0 until 8) {
            v = (v shl 1) or bitList[i * 8 + b]
        }
        v
    }
    val eccCodewords = rsRemainder(dataCodewords, 15)
    val finalStream = ArrayList<Int>((55 + 15) * 8)
    for (cw in dataCodewords) pushBits(cw, 8)
    for (ew in eccCodewords) pushBits(ew, 8)

    // Zigzag placement from bottom-right upward
    var bitPtr = 0
    var col = size - 1
    var upward = true
    while (col > 0) {
        if (col == 6) col--
        val rows = if (upward) (size - 1 downTo 0) else (0 until size)
        for (row in rows) {
            for (cOffset in 0..1) {
                val c = col - cOffset
                if (!reserved[row][c]) {
                    val bit = if (bitPtr < finalStream.size) finalStream[bitPtr++] else 0
                    grid[row][c] = bit == 1
                }
            }
        }
        col -= 2
        upward = !upward
    }

    // Apply mask 0: (row + col) % 2 == 0 on non-reserved modules
    for (r in 0 until size) {
        for (c in 0 until size) {
            if (!reserved[r][c] && ((r + c) % 2 == 0)) {
                grid[r][c] = !grid[r][c]
            }
        }
    }

    // Write format info for ECC Level L (01) and Mask 0 (000) -> bits 111011111000100
    val formatBits = intArrayOf(1, 1, 1, 0, 1, 1, 1, 1, 1, 0, 0, 0, 1, 0, 0)
    val primaryCells = listOf(
        Pair(8, 0), Pair(8, 1), Pair(8, 2), Pair(8, 3), Pair(8, 4), Pair(8, 5), Pair(8, 7), Pair(8, 8),
        Pair(7, 8), Pair(5, 8), Pair(4, 8), Pair(3, 8), Pair(2, 8), Pair(1, 8), Pair(0, 8),
    )
    for (i in formatBits.indices) {
        val (r, c) = primaryCells[i]
        grid[r][c] = formatBits[i] == 1
    }
    val secondaryCells = listOf(
        Pair(size - 1, 8), Pair(size - 2, 8), Pair(size - 3, 8), Pair(size - 4, 8), Pair(size - 5, 8), Pair(size - 6, 8), Pair(size - 7, 8),
        Pair(8, size - 8), Pair(8, size - 7), Pair(8, size - 6), Pair(8, size - 5), Pair(8, size - 4), Pair(8, size - 3), Pair(8, size - 2), Pair(8, size - 1),
    )
    for (i in formatBits.indices) {
        val (r, c) = secondaryCells[i]
        grid[r][c] = formatBits[i] == 1
    }

    return grid
}
@Composable
private fun PendingRequestRow(
    request: PartySongRequest,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ROW_SHAPE)
            .background(Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = request.track.title.ifBlank { request.track.videoId },
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${request.track.artist.ifBlank { "OA Lab" }} · req: ${request.requestedByName.ifBlank { "Member" }}",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Approve",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = Color(0xFF4ADE80),
            modifier = Modifier
                .clip(ROW_SHAPE)
                .background(Color.White.copy(alpha = 0.12f))
                .clickable { onApprove() }
                .padding(horizontal = 10.dp, vertical = 6.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = "Reject",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = Color(0xFFF87171),
            modifier = Modifier
                .clip(ROW_SHAPE)
                .background(Color.White.copy(alpha = 0.08f))
                .clickable { onReject() }
                .padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}
