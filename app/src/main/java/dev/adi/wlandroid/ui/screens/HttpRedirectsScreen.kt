package dev.adi.wlandroid.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AltRoute
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adi.wlandroid.AppContainer
import dev.adi.wlandroid.core.model.HttpRedirectHop
import dev.adi.wlandroid.ui.components.EmptyStateCard
import dev.adi.wlandroid.ui.components.KeyValueRow
import dev.adi.wlandroid.ui.components.NetCard
import dev.adi.wlandroid.ui.components.StatusPill
import dev.adi.wlandroid.ui.components.ToolTopBar
import dev.adi.wlandroid.ui.components.copyToClipboard
import dev.adi.wlandroid.ui.theme.NetColors

@Composable
fun HttpRedirectsScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val stateHolder = container.stateHolder
    val st by stateHolder.redirectState.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NetColors.Background)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        ToolTopBar(title = "HTTP Redirects", onBack = onBack)

        NetCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = st.url,
                    onValueChange = { stateHolder.setRedirectUrl(it) },
                    enabled = !st.isLoading,
                    label = { Text("URL or Domain") },
                    trailingIcon = {
                        Row {
                            if (st.url.isNotBlank()) {
                                IconButton(onClick = { copyToClipboard(context, "URL", st.url) }) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(18.dp))
                                }
                                if (!st.isLoading) {
                                    IconButton(onClick = { stateHolder.setRedirectUrl("") }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        if (st.isLoading) stateHolder.stopRedirectTrace()
                        else stateHolder.startRedirectTrace()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (st.isLoading) NetColors.Rose else NetColors.Cyan,
                        contentColor = NetColors.OnAccent
                    ),
                    modifier = Modifier.height(54.dp)
                ) {
                    Icon(
                        imageVector = if (st.isLoading) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = if (st.isLoading) "Stop" else "Trace Redirects"
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = "Follows 301, 302, 303, 307 & 308 redirects (incl. HTTP ↔ HTTPS) without downloading page bodies.",
                color = NetColors.TextMuted,
                fontSize = 11.sp
            )

            if (st.isLoading) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = NetColors.Cyan,
                    trackColor = NetColors.SurfaceElevated
                )
            }

            st.errorMsg?.let { err ->
                Spacer(Modifier.height(8.dp))
                Text(err, color = NetColors.Rose, fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(10.dp))

        val res = st.result
        if (res == null && !st.isLoading) {
            EmptyStateCard(
                icon = Icons.AutoMirrored.Filled.AltRoute,
                title = "Trace HTTP Redirect Chain",
                subtitle = "Enter a URL (e.g. http://example.com) and tap Play to inspect every redirect hop, status code, Location header, and final destination."
            )
        } else if (res != null) {
            val redirectCount = res.hops.count { it.isRedirect }
            val lastCode = res.hops.lastOrNull()?.statusCode

            NetCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Summary",
                        color = NetColors.Cyan,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )
                    val (pillText, pillFg, pillBg) = when {
                        res.loopDetected -> Triple("LOOP", NetColors.Rose, NetColors.RoseDim)
                        res.maxHopsReached -> Triple("MAX HOPS", NetColors.Amber, NetColors.AmberDim)
                        lastCode != null && lastCode in 200..299 -> Triple("$lastCode OK", NetColors.Emerald, NetColors.EmeraldDim)
                        lastCode != null && lastCode >= 400 -> Triple("HTTP $lastCode", NetColors.Rose, NetColors.RoseDim)
                        lastCode != null -> Triple("HTTP $lastCode", NetColors.Amber, NetColors.AmberDim)
                        else -> Triple("FAILED", NetColors.Rose, NetColors.RoseDim)
                    }
                    StatusPill(pillText, textColor = pillFg, containerColor = pillBg)
                }
                Spacer(Modifier.height(6.dp))
                KeyValueRow("Hops / Redirects", "${res.hops.size} hop(s) • $redirectCount redirect(s)")
                KeyValueRow("Total Time", "${res.totalTimeMs} ms")
                KeyValueRow("Final URL", res.finalUrl, valueColor = NetColors.Cyan, copyable = true)
            }

            Spacer(Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(bottom = 14.dp)
            ) {
                itemsIndexed(res.hops, key = { idx, hop -> "${idx}_${hop.step}" }) { idx, hop ->
                    RedirectHopCard(
                        hop = hop,
                        onCopyUrl = { copyToClipboard(context, "Hop #${hop.step} URL", hop.url) }
                    )
                    if (idx < res.hops.lastIndex) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.ArrowDownward,
                                contentDescription = null,
                                tint = NetColors.Cyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RedirectHopCard(
    hop: HttpRedirectHop,
    onCopyUrl: () -> Unit
) {
    val (fg, bg) = when (hop.statusCode) {
        in 200..299 -> NetColors.Emerald to NetColors.EmeraldDim
        in 300..399 -> NetColors.Amber to NetColors.AmberDim
        else -> NetColors.Rose to NetColors.RoseDim
    }

    NetCard(
        modifier = Modifier.clickable { onCopyUrl() }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(NetColors.CyanDim),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${hop.step}",
                        color = NetColors.Cyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                StatusPill(
                    text = "${hop.statusCode} ${hop.statusMessage}".trim(),
                    textColor = fg,
                    containerColor = bg
                )
            }
            Text(
                text = "${hop.responseTimeMs} ms",
                color = NetColors.TextSecondary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = hop.url,
                color = NetColors.TextPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f).padding(end = 6.dp)
            )
            Icon(
                imageVector = Icons.Default.ContentCopy,
                contentDescription = "Copy URL",
                tint = NetColors.TextMuted,
                modifier = Modifier.size(16.dp)
            )
        }

        if (!hop.locationHeader.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            KeyValueRow("Location", hop.locationHeader, copyable = true)
        }
        if (!hop.serverHeader.isNullOrBlank()) {
            KeyValueRow("Server", hop.serverHeader)
        }
        if (!hop.contentType.isNullOrBlank()) {
            KeyValueRow("Content-Type", hop.contentType)
        }
    }
}
