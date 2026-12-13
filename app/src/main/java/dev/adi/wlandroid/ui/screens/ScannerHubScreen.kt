package dev.adi.wlandroid.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adi.wlandroid.AppContainer
import dev.adi.wlandroid.ui.theme.NetColors

@Composable
fun ScannerHubScreen(
    container: AppContainer,
    onPingHost: (String) -> Unit
) {
    val stateHolder = container.stateHolder
    val selectedTab by stateHolder.scannerTab.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NetColors.Background)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = "Scanner",
            color = NetColors.TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(10.dp))

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = selectedTab == 0,
                onClick = { stateHolder.setScannerTab(0) },
                shape = SegmentedButtonDefaults.itemShape(0, 2)
            ) {
                Text("LAN Scanner")
            }
            SegmentedButton(
                selected = selectedTab == 1,
                onClick = { stateHolder.setScannerTab(1) },
                shape = SegmentedButtonDefaults.itemShape(1, 2)
            ) {
                Text("Port Scanner")
            }
        }

        Spacer(Modifier.height(10.dp))

        if (selectedTab == 0) {
            LanScannerScreen(
                container = container,
                onScanPorts = { ip -> stateHolder.openPortScannerForHost(ip) },
                onPingHost = onPingHost,
                embedded = true
            )
        } else {
            PortScannerScreen(
                container = container,
                embedded = true
            )
        }
    }
}
