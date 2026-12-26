package dev.adi.wlandroid.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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

@OptIn(ExperimentalLayoutApi::class)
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
                subtitle = "Enter a URL (e.g. http://example.com) and tap Play to inspect every redirect hop, status code, TLS info, headers, and final destination."
            )
        } else if (res != null) {
            val redirectCount = res.hops.count { it.isRedirect }
            val lastHop = res.hops.lastOrNull()
            val lastCode = lastHop?.statusCode
            val hasHttpsUpgrade = res.hops.any { it.isHttpsUpgrade }
            val hasCrossDomain = res.hops.any { it.isCrossDomain }
            val hasHsts = lastHop?.hsts != null

            val (pillText, pillFg, pillBg, summaryBorder, summaryBg) = when {
                res.loopDetected -> Quintuple(
                    "LOOP", NetColors.Rose, NetColors.RoseDim, NetColors.Rose.copy(alpha = 0.7f), NetColors.RoseDim.copy(alpha = 0.45f)
                )
                res.maxHopsReached -> Quintuple(
                    "MAX HOPS", NetColors.Amber, NetColors.AmberDim, NetColors.Amber.copy(alpha = 0.7f), NetColors.AmberDim.copy(alpha = 0.45f)
                )
                lastCode != null && lastCode in 200..299 -> Quintuple(
                    "$lastCode OK", NetColors.Emerald, NetColors.EmeraldDim, NetColors.Cyan.copy(alpha = 0.65f), NetColors.CyanDim.copy(alpha = 0.42f)
                )
                lastCode != null && lastCode >= 400 -> Quintuple(
                    "HTTP $lastCode", NetColors.Rose, NetColors.RoseDim, NetColors.Rose.copy(alpha = 0.65f), NetColors.RoseDim.copy(alpha = 0.42f)
                )
                lastCode != null -> Quintuple(
                    "HTTP $lastCode", NetColors.Amber, NetColors.AmberDim, NetColors.Amber.copy(alpha = 0.65f), NetColors.AmberDim.copy(alpha = 0.42f)
                )
                else -> Quintuple(
                    "FAILED", NetColors.Rose, NetColors.RoseDim, NetColors.Rose.copy(alpha = 0.65f), NetColors.RoseDim.copy(alpha = 0.42f)
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 14.dp)
            ) {
                item {
                    // Distinctly tinted & accented Summary card so it separates cleanly from hop cards
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = summaryBg,
                        border = BorderStroke(1.5.dp, summaryBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Info,
                                        contentDescription = null,
                                        tint = NetColors.Cyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Trace Summary",
                                        color = NetColors.TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    )
                                }
                                StatusPill(pillText, textColor = pillFg, containerColor = pillBg)
                            }

                            Spacer(Modifier.height(8.dp))
                            HorizontalDivider(color = summaryBorder.copy(alpha = 0.45f))
                            Spacer(Modifier.height(8.dp))

                            KeyValueRow("Hops / Redirects", "${res.hops.size} hop(s) • $redirectCount redirect(s)")
                            KeyValueRow("Total Time", "${res.totalTimeMs} ms")
                            lastHop?.httpProtocol?.let { proto ->
                                val tlsPart = lastHop.tlsVersion?.let { " • $it" } ?: ""
                                KeyValueRow("Final Protocol", "$proto$tlsPart")
                            }
                            lastHop?.resolvedIp?.let { ip ->
                                KeyValueRow("Final Server IP", ip, copyable = true)
                            }
                            KeyValueRow("Initial URL", res.initialUrl, copyable = true)
                            KeyValueRow("Final URL", res.finalUrl, valueColor = NetColors.Cyan, copyable = true)

                            if (hasHttpsUpgrade || hasCrossDomain || hasHsts) {
                                Spacer(Modifier.height(8.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (hasHttpsUpgrade) {
                                        StatusPill("HTTPS Upgrade", textColor = NetColors.Emerald, containerColor = NetColors.EmeraldDim)
                                    }
                                    if (hasCrossDomain) {
                                        StatusPill("Cross-Domain", textColor = NetColors.Amber, containerColor = NetColors.AmberDim)
                                    }
                                    if (hasHsts) {
                                        StatusPill("HSTS Enabled", textColor = NetColors.Cyan, containerColor = NetColors.CyanDim)
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "REDIRECT CHAIN (${res.hops.size})",
                        color = NetColors.TextMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.1.sp,
                        modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
                    )
                }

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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RedirectHopCard(
    hop: HttpRedirectHop,
    onCopyUrl: () -> Unit
) {
    var headersExpanded by remember(hop.step, hop.url) { mutableStateOf(false) }

    val (fg, bg) = when (hop.statusCode) {
        in 200..299 -> NetColors.Emerald to NetColors.EmeraldDim
        in 300..399 -> NetColors.Amber to NetColors.AmberDim
        else -> NetColors.Rose to NetColors.RoseDim
    }

    val redirectKind = when (hop.statusCode) {
        301, 308 -> "Permanent"
        302, 307 -> "Temporary"
        303 -> "See Other"
        else -> null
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

        if (redirectKind != null || hop.httpProtocol != null || hop.isHttpsUpgrade || hop.isCrossDomain) {
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                hop.httpProtocol?.let {
                    StatusPill(it, textColor = NetColors.TextSecondary, containerColor = NetColors.SurfaceElevated)
                }
                redirectKind?.let {
                    StatusPill(it, textColor = NetColors.Amber, containerColor = NetColors.AmberDim)
                }
                if (hop.isHttpsUpgrade) {
                    StatusPill("HTTP → HTTPS", textColor = NetColors.Emerald, containerColor = NetColors.EmeraldDim)
                }
                if (hop.isCrossDomain) {
                    StatusPill("Cross-Domain", textColor = NetColors.Rose, containerColor = NetColors.RoseDim)
                }
            }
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

        Spacer(Modifier.height(6.dp))
        hop.resolvedIp?.let { KeyValueRow("Resolved IP", it, copyable = true) }
        if (!hop.locationHeader.isNullOrBlank()) {
            KeyValueRow("Location", hop.locationHeader, copyable = true)
        }
        hop.serverHeader?.takeIf { it.isNotBlank() }?.let { KeyValueRow("Server", it) }
        hop.poweredBy?.takeIf { it.isNotBlank() }?.let { KeyValueRow("X-Powered-By", it) }
        hop.contentType?.takeIf { it.isNotBlank() }?.let { KeyValueRow("Content-Type", it) }
        hop.contentLength?.let { KeyValueRow("Content-Length", formatBytes(it)) }
        if (hop.tlsVersion != null) {
            KeyValueRow("TLS", "${hop.tlsVersion}${hop.tlsCipher?.let { " • $it" } ?: ""}")
        }
        hop.cacheControl?.takeIf { it.isNotBlank() }?.let { KeyValueRow("Cache-Control", it) }
        hop.hsts?.takeIf { it.isNotBlank() }?.let { KeyValueRow("HSTS", it) }
        if (hop.setCookieCount > 0) {
            KeyValueRow("Set-Cookie", "${hop.setCookieCount} cookie(s) set")
        }

        if (hop.allHeaders.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = NetColors.Border.copy(alpha = 0.5f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { headersExpanded = !headersExpanded }
                    .padding(top = 6.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "All Response Headers (${hop.allHeaders.size})",
                    color = NetColors.Cyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    imageVector = if (headersExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = NetColors.Cyan,
                    modifier = Modifier.size(18.dp)
                )
            }
            AnimatedVisibility(visible = headersExpanded) {
                Column(modifier = Modifier.padding(top = 4.dp)) {
                    hop.allHeaders.forEach { (k, v) ->
                        KeyValueRow(k, v, copyable = true)
                    }
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_048_576L -> "%.2f MB (%d B)".format(bytes / 1_048_576.0, bytes)
    bytes >= 1024L -> "%.1f KB (%d B)".format(bytes / 1024.0, bytes)
    else -> "$bytes B"
}

private data class Quintuple<A, B, C, D, E>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
    val fifth: E
)
