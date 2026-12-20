package dev.kyralabs.pingogram.core.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.R
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews

/**
 * Stage 0 verification surface for the liquid-glass component layer: a hard-edged
 * colorful backdrop (refraction is invisible over a smooth gradient) with every
 * glass component over it. Not shipped UI; the real surfaces land in stage 1+.
 */
@PingogramPreviews
@Composable
private fun GlassComponentsPreview() {
    PingogramPreview {
        val backdrop = rememberGlassBackdrop()
        var selectedTab by remember { mutableIntStateOf(0) }
        var slider by remember { mutableFloatStateOf(0.4f) }
        Box(Modifier.fillMaxSize()) {
            // The sampled content layer: hard-edged shapes so the lens bend shows.
            Box(
                Modifier
                    .fillMaxSize()
                    .glassBackdropSource(backdrop)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF0F2027), Color(0xFF2C5364), Color(0xFF5EEAD4)),
                        ),
                    ),
            ) {
                Box(
                    Modifier
                        .padding(start = 40.dp, top = 80.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFF6B9D))
                        .padding(70.dp),
                )
                Text(
                    "Liquid glass backdrop — text bends at the edges",
                    color = Color.White,
                    modifier = Modifier.padding(start = 24.dp, top = 300.dp),
                )
            }
            CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    GlassPanel(Modifier.fillMaxWidth()) {
                        Text(
                            "GlassPanel",
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                    GlassButton(onClick = {}) { Text("GlassButton") }
                    GlassChip(selected = true, onClick = {}, label = "Selected chip")
                    GlassChip(selected = false, onClick = {}, label = "Chip")
                    GlassSlider(
                        value = slider,
                        valueRange = 0f..1f,
                        onValueChange = { slider = it },
                        onValueChangeFinished = {},
                    )
                    GlassBottomBar(
                        items = listOf(
                            "Chats" to painterResource(R.drawable.ic_chat),
                            "Calls" to painterResource(R.drawable.ic_call),
                            "Add" to painterResource(R.drawable.ic_add),
                        ),
                        selectedIndex = selectedTab,
                        onSelect = { selectedTab = it },
                    )
                }
            }
        }
    }
}
