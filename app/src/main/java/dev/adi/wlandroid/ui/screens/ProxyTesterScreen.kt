package dev.adi.wlandroid.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adi.wlandroid.AppContainer
import dev.adi.wlandroid.core.model.ProxyType
import dev.adi.wlandroid.ui.components.EmptyStateCard
import dev.adi.wlandroid.ui.components.KeyValueRow
import dev.adi.wlandroid.ui.components.NetCard
import dev.adi.wlandroid.ui.components.StatusPill
import dev.adi.wlandroid.ui.components.ToolTopBar
import dev.adi.wlandroid.ui.theme.NetColors

@Composable
fun ProxyTesterScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val stateHolder = container.stateHolder
    val st by stateHolder.proxyState.collectAsState()
    var showPassword by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NetColors.Background)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .verticalScroll(rememberScrollState())
    ) {
        ToolTopBar(title = "Proxy Tester", onBack = onBack)

        NetCard {
            // 1. Clean full-width protocol selector
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ProxyType.entries.forEachIndexed { idx, type ->
                    SegmentedButton(
                        selected = st.proxyType == type,
                        enabled = !st.isTesting,
                        onClick = { stateHolder.setProxyType(type) },
                        shape = SegmentedButtonDefaults.itemShape(idx, ProxyType.entries.size)
                    ) {
                        Text(type.title, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // 2. Full-width Host / IP / URL paste input
            OutlinedTextField(
                value = st.host,
                onValueChange = { stateHolder.setProxyHost(it) },
                enabled = !st.isTesting,
                label = { Text("Proxy IP, Domain, or URL") },
                trailingIcon = {
                    if (st.host.isNotBlank() && !st.isTesting) {
                        IconButton(onClick = { stateHolder.setProxyHost("") }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))

            // 3. Port + full-height Test / Stop button balanced nicely
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = st.portText,
                    onValueChange = { stateHolder.setProxyPort(it) },
                    enabled = !st.isTesting,
                    label = { Text("Port") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        if (st.isTesting) stateHolder.stopProxyTest()
                        else stateHolder.startProxyTest()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (st.isTesting) NetColors.Rose else NetColors.Cyan,
                        contentColor = NetColors.OnAccent
                    ),
                    modifier = Modifier
                        .weight(1.25f)
                        .height(54.dp)
                ) {
                    Icon(
                        imageVector = if (st.isTesting) Icons.Default.Stop else Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (st.isTesting) "Stop" else "Test Proxy",
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = "Paste host:port, http://host:port, socks4://host:port, or socks5://user:pass@host:port to auto-fill all fields.",
                color = NetColors.TextMuted,
                fontSize = 11.sp
            )

            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = NetColors.Border.copy(alpha = 0.5f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { stateHolder.setProxyAuthExpanded(!st.authExpanded) }
                    .padding(top = 8.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (st.proxyType == ProxyType.SOCKS4) "User ID & Test URL" else "Authentication & Test URL",
                    color = NetColors.Cyan,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    imageVector = if (st.authExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = NetColors.Cyan,
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(visible = st.authExpanded) {
                Column(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (st.proxyType == ProxyType.SOCKS4) {
                        OutlinedTextField(
                            value = st.username,
                            onValueChange = { stateHolder.setProxyUsername(it) },
                            enabled = !st.isTesting,
                            label = { Text("User ID (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = st.username,
                                onValueChange = { stateHolder.setProxyUsername(it) },
                                enabled = !st.isTesting,
                                label = { Text("Username") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = st.password,
                                onValueChange = { stateHolder.setProxyPassword(it) },
                                enabled = !st.isTesting,
                                label = { Text("Password") },
                                singleLine = true,
                                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showPassword = !showPassword }) {
                                        Icon(
                                            imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = st.testUrl,
                        onValueChange = { stateHolder.setProxyTestUrl(it) },
                        enabled = !st.isTesting,
                        label = { Text("Test URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (st.isTesting) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = NetColors.Cyan,
                    trackColor = NetColors.SurfaceElevated
                )
            }

            if (st.errorMsg != null && st.result == null) {
                Spacer(Modifier.height(8.dp))
                Text(st.errorMsg!!, color = NetColors.Rose, fontSize = 12.sp)
            }
        }

        Spacer(Modifier.height(12.dp))

        val res = st.result
        if (res == null && !st.isTesting) {
            EmptyStateCard(
                icon = Icons.Default.Hub,
                title = "Test HTTP, SOCKS4, or SOCKS5 Proxy",
                subtitle = "Checks TCP reachability, response latency, HTTP status, exit IP, country/ISP, and anonymity hint."
            )
        } else if (res != null) {
            val (statusLabel, fg, bg, border) = when {
                res.working -> ProxyQuad("WORKING", NetColors.Emerald, NetColors.EmeraldDim, NetColors.Emerald.copy(alpha = 0.65f))
                res.reachable -> ProxyQuad("FAILED", NetColors.Amber, NetColors.AmberDim, NetColors.Amber.copy(alpha = 0.65f))
                else -> ProxyQuad("UNREACHABLE", NetColors.Rose, NetColors.RoseDim, NetColors.Rose.copy(alpha = 0.65f))
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = bg.copy(alpha = 0.35f),
                border = BorderStroke(1.5.dp, border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Proxy Test Result",
                            color = NetColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                        StatusPill(statusLabel, textColor = fg, containerColor = bg)
                    }

                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = border.copy(alpha = 0.45f))
                    Spacer(Modifier.height(8.dp))

                    KeyValueRow("Proxy", res.proxyAddress, copyable = true)
                    KeyValueRow("Type", res.proxyType.title)
                    KeyValueRow(
                        "TCP Reachable",
                        if (res.reachable) "Yes" else "No",
                        valueColor = if (res.reachable) NetColors.Emerald else NetColors.Rose
                    )
                    res.tcpLatencyMs?.let { KeyValueRow("TCP Latency", "$it ms") }
                    res.totalTimeMs?.let { KeyValueRow("Total Response", "$it ms") }
                    res.httpStatusCode?.let { KeyValueRow("HTTP Status", it.toString()) }
                    res.exitIp?.let { KeyValueRow("Exit IP", it, valueColor = NetColors.Cyan, copyable = true) }
                    res.exitLocation?.let { KeyValueRow("Exit Location", it) }
                    res.exitIsp?.let { KeyValueRow("Exit ISP / ASN", it) }
                    res.anonymityHint?.let { KeyValueRow("Anonymity", it) }
                    KeyValueRow("Test URL", res.testUrl, copyable = true)
                    res.errorMsg?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, color = NetColors.Rose, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}

private data class ProxyQuad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
