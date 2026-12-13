package dev.adi.wlandroid.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adi.wlandroid.AppContainer
import dev.adi.wlandroid.ui.components.KeyValueRow
import dev.adi.wlandroid.ui.components.NetCard
import dev.adi.wlandroid.ui.components.SparklineChart
import dev.adi.wlandroid.ui.components.StatusPill
import dev.adi.wlandroid.ui.components.ToolTopBar
import dev.adi.wlandroid.ui.components.copyToClipboard
import dev.adi.wlandroid.ui.theme.NetColors
import kotlin.math.sqrt

@Composable
fun PingScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val stateHolder = container.stateHolder
    val st by stateHolder.pingState.collectAsState()

    val rtts = st.samples.mapNotNull { it.rttMs }
    val loss = if (st.samples.isNotEmpty()) {
        ((st.samples.size - rtts.size) * 100.0 / st.samples.size)
    } else 0.0
    val jitter = if (rtts.size > 1) {
        val avg = rtts.average()
        sqrt(rtts.map { (it - avg) * (it - avg) }.average())
    } else null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NetColors.Background)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        ToolTopBar(title = "Ping", onBack = onBack)

        NetCard {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = st.host,
                    onValueChange = { stateHolder.setPingHost(it) },
                    label = { Text("Host / IP") },
                    trailingIcon = {
                        if (st.host.isNotBlank()) {
                            IconButton(onClick = { copyToClipboard(context, "Host", st.host) }) {
                                Icon(Icons.Default.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        if (st.isRunning) stateHolder.stopPing()
                        else stateHolder.startPing()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (st.isRunning) NetColors.Rose else NetColors.Cyan,
                        contentColor = NetColors.OnAccent
                    )
                ) {
                    Icon(if (st.isRunning) Icons.Default.Stop else Icons.Default.PlayArrow, null)
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = !st.useTcp,
                    onClick = { stateHolder.setPingMode(false) },
                    enabled = !st.isRunning,
                    label = { Text("ICMP Ping") }
                )
                FilterChip(
                    selected = st.useTcp,
                    onClick = { stateHolder.setPingMode(true) },
                    enabled = !st.isRunning,
                    label = { Text("TCP Ping") }
                )
                if (st.useTcp) {
                    OutlinedTextField(
                        value = st.tcpPortText,
                        onValueChange = { stateHolder.setPingTcpPort(it) },
                        enabled = !st.isRunning,
                        label = { Text("Port") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            SparklineChart(values = rtts, maxSlots = 60, modifier = Modifier.fillMaxWidth().height(92.dp))
            Spacer(Modifier.height(8.dp))
            KeyValueRow("Sent / Received", "${st.samples.size} / ${rtts.size} (${"%.0f".format(loss)}% loss)")
            KeyValueRow(
                "Min / Avg / Max",
                if (rtts.isNotEmpty()) {
                    "${"%.1f".format(rtts.min())} / ${"%.1f".format(rtts.average())} / ${"%.1f".format(rtts.max())} ms"
                } else "--"
            )
            KeyValueRow("Jitter (stddev)", jitter?.let { "${"%.2f".format(it)} ms" } ?: "--")
        }

        Spacer(Modifier.height(10.dp))
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            items(st.samples.reversed()) { s ->
                NetCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "seq=${s.sequence}" + (s.ttl?.let { " • ttl=$it" } ?: ""),
                            color = NetColors.TextPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp
                        )
                        if (s.rttMs != null) {
                            StatusPill("${"%.1f".format(s.rttMs)} ms")
                        } else {
                            StatusPill(
                                text = s.error?.take(20) ?: "TIMEOUT",
                                textColor = NetColors.Rose,
                                containerColor = NetColors.RoseDim
                            )
                        }
                    }
                }
            }
        }
    }
}
