package com.zenlink.hydra

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zenlink.hydra.core.designsystem.HydraMono
import com.zenlink.hydra.core.designsystem.Ink0
import com.zenlink.hydra.core.designsystem.Ink1
import com.zenlink.hydra.core.designsystem.Ink2
import com.zenlink.hydra.core.designsystem.TextHi
import com.zenlink.hydra.core.designsystem.TextMid

@Composable
fun CrashReportScreen(
    report: String,
    onContinue: () -> Unit,
) {
    val context = LocalContext.current
    var copied by remember(report) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Ink0)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Text(
            text = "HYDRA closed unexpectedly",
            style = MaterialTheme.typography.headlineSmall,
            color = TextHi,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "A local crash report is ready. Copy it before continuing, then paste it into your message.",
            style = MaterialTheme.typography.bodyMedium,
            color = TextMid,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "It stays on this device and is not sent automatically. Review it before sharing; exception details may contain private information.",
            style = MaterialTheme.typography.labelSmall,
            color = TextMid,
        )
        Spacer(Modifier.height(16.dp))
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            color = Ink1,
            shape = RoundedCornerShape(16.dp),
        ) {
            SelectionContainer {
                Text(
                    text = report,
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = HydraMono,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    ),
                    color = TextMid,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(ClipData.newPlainText("HYDRA crash log", report))
                        copied = true
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Ink2, contentColor = TextHi),
                shape = RoundedCornerShape(24.dp),
            ) {
                Text(if (copied) "Copied" else "Copy crash log")
            }
            TextButton(onClick = onContinue) {
                Text("Continue to Hydra", color = TextHi)
            }
        }
    }
}
