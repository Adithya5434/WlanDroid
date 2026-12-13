package dev.adi.wlandroid.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adi.wlandroid.AppContainer
import dev.adi.wlandroid.ui.components.EmptyStateCard
import dev.adi.wlandroid.ui.components.NetCard
import dev.adi.wlandroid.ui.components.StatusPill
import dev.adi.wlandroid.ui.components.ToolTopBar
import dev.adi.wlandroid.ui.components.copyToClipboard
import dev.adi.wlandroid.ui.theme.NetColors

@Composable
fun WolScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val stateHolder = container.stateHolder
    val st by stateHolder.wolState.collectAsState()
    val liveVendor = stateHolder.lookupVendorForMac(st.mac)

    LaunchedEffect(Unit) {
        stateHolder.refreshWolCandidates()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NetColors.Background)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        ToolTopBar(title = "Wake on LAN", onBack = onBack)

        NetCard {
            OutlinedTextField(
                value = st.mac,
                onValueChange = { stateHolder.setWolMac(it) },
                label = { Text("Target MAC Address (AA:BB:CC:DD:EE:FF)") },
                trailingIcon = {
                    if (st.mac.isNotBlank()) {
                        IconButton(onClick = { copyToClipboard(context, "MAC Address", st.mac) }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy MAC", modifier = Modifier.size(18.dp))
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (!liveVendor.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text("Vendor: $liveVendor", color = NetColors.Cyan, fontSize = 12.sp)
            }

            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = st.label,
                onValueChange = { stateHolder.setWolLabel(it) },
                label = { Text("Device Name / Label (optional, e.g. My PC)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = st.broadcastIp,
                    onValueChange = { stateHolder.setWolBroadcastIp(it) },
                    label = { Text("Broadcast / Target IP") },
                    singleLine = true,
                    modifier = Modifier.weight(1.7f)
                )
                OutlinedTextField(
                    value = st.portText,
                    onValueChange = { stateHolder.setWolPortText(it) },
                    label = { Text("Port") },
                    singleLine = true,
                    modifier = Modifier.weight(0.8f)
                )
            }

            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = st.portText == "9",
                    onClick = { stateHolder.setWolPortText("9") },
                    label = { Text("UDP 9", fontSize = 12.sp) }
                )
                FilterChip(
                    selected = st.portText == "7",
                    onClick = { stateHolder.setWolPortText("7") },
                    label = { Text("UDP 7", fontSize = 12.sp) }
                )
                FilterChip(
                    selected = st.broadcastIp == "255.255.255.255",
                    onClick = { stateHolder.setWolBroadcastIp("255.255.255.255") },
                    label = { Text("255.255.255.255", fontSize = 12.sp) }
                )
            }

            st.statusMsg?.let { msg ->
                Spacer(Modifier.height(8.dp))
                Text(
                    text = msg,
                    color = if (st.isError) NetColors.Rose else NetColors.Emerald,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { stateHolder.saveCurrentWolDevice() },
                    modifier = Modifier.weight(0.95f)
                ) {
                    Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Save Device", fontSize = 13.sp)
                }
                Button(
                    onClick = { stateHolder.sendWolPacket() },
                    enabled = !st.isSending,
                    modifier = Modifier.weight(1.35f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NetColors.Cyan,
                        contentColor = NetColors.OnAccent
                    )
                ) {
                    Icon(Icons.Default.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (st.isSending) "Sending..." else "Wake Now", fontSize = 13.sp)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(
            text = "Saved & Discovered Devices (${st.candidates.size})",
            color = NetColors.TextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(6.dp))

        if (st.candidates.isEmpty()) {
            EmptyStateCard(
                icon = Icons.Default.Devices,
                title = "No Saved MAC Devices Yet",
                subtitle = "Enter any MAC address and tap Save Device (or Wake Now to auto-save) for quick one-tap wake."
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 14.dp)
            ) {
                items(st.candidates, key = { it.mac }) { dev ->
                    NetCard(
                        modifier = Modifier.clickable { stateHolder.selectWolCandidate(dev) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dev.label, color = NetColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(
                                    text = "${dev.ip}:${dev.port} • ${dev.mac}",
                                    color = NetColors.Cyan,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp
                                )
                                dev.vendor?.let {
                                    Text(it, color = NetColors.TextSecondary, fontSize = 11.sp)
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusPill(
                                    text = if (dev.isSaved) "SAVED" else "FOUND",
                                    textColor = if (dev.isSaved) NetColors.Emerald else NetColors.Cyan,
                                    containerColor = if (dev.isSaved) NetColors.EmeraldDim else NetColors.CyanDim
                                )
                                if (dev.isSaved) {
                                    IconButton(
                                        onClick = { stateHolder.deleteSavedWolDevice(dev.mac) },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.DeleteOutline,
                                            contentDescription = "Delete Saved Device",
                                            tint = NetColors.Rose,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
