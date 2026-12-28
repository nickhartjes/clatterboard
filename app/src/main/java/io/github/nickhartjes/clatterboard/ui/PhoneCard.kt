package io.github.nickhartjes.clatterboard.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import io.github.nickhartjes.clatterboard.phone.Phone
import kotlin.math.floor

/** Shows the code that opens the phone page. Opening this card is what gives phones access. */
@Composable
internal fun PhoneCard(phone: Phone, onClose: () -> Unit) {
    val port by phone.ready.collectAsState()
    val address = remember(port) { port?.let(phone::address) }
    val done = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        phone.allow()
        done.requestFocus()
    }
    BackHandler(onBack = onClose)

    Box(Modifier.fillMaxSize().background(Color(0xD9000000)), contentAlignment = Alignment.Center) {
        Row(
            Modifier.background(Ground, RoundedCornerShape(16.dp)).padding(32.dp),
            horizontalArrangement = Arrangement.spacedBy(32.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (address != null) QrCode(address)
            Column(Modifier.width(360.dp)) {
                Label("Connect a phone", 28.sp, Amber)
                Spacer(Modifier.height(10.dp))
                Label(
                    if (address != null) {
                        "Scan the code with a phone on the same Wi-Fi. Then send messages, and plan your Home Departures."
                    } else {
                        "No home network found. Connect the TV to your Wi-Fi or network cable, then open this again."
                    },
                    18.sp,
                    Ivory,
                    maxLines = 5,
                )
                Spacer(Modifier.height(10.dp))
                Label(address.orEmpty(), 15.sp, Muted, maxLines = 2)
                Spacer(Modifier.height(10.dp))
                Label(
                    "Anyone who has the code can write on the board, while it is on screen. Turning this off makes the code useless.",
                    15.sp,
                    Muted,
                    maxLines = 4,
                )
                Spacer(Modifier.height(16.dp))
                Item("Done", Modifier.focusRequester(done), onClick = onClose)
                Item("Turn off phone access") {
                    phone.forbid()
                    onClose()
                }
            }
        }
    }
}

@Composable
private fun QrCode(text: String) {
    val code = remember(text) {
        QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0))
    }
    // The white border is part of the code: scanners need it.
    Box(Modifier.background(Color.White, RoundedCornerShape(12.dp)).padding(24.dp)) {
        Canvas(Modifier.size(232.dp)) {
            // Whole pixels, so that no hairlines show between the modules.
            val cell = floor(size.width / code.width)
            val edge = floor((size.width - cell * code.width) / 2)
            for (y in 0 until code.height) {
                for (x in 0 until code.width) {
                    if (code[x, y]) drawRect(Color.Black, Offset(edge + x * cell, edge + y * cell), Size(cell, cell))
                }
            }
        }
    }
}
