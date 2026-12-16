package ai.antigem.fastai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.fastai.data.character.CharacterDef
import ai.antigem.fastai.data.character.Characters
import ai.antigem.fastai.ui.components.AnimatedCharacter
import ai.antigem.fastai.ui.components.VoiceUiState

/**
 * Dark premium character picker: the four FAST AI characters as animated
 * cards in a mobile-first 2×2 grid. Each card plays the character's
 * entrance + idle animation in compact form; tapping a card selects it.
 */
@Composable
fun CharacterSelectionScreen(
    onBack: () -> Unit,
    onSelect: (CharacterDef) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF050914), Color(0xFF0B1026), Color(0xFF050914))
                )
            )
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF141C33))
                        .border(1.dp, Color(0xFF2A3A5F), CircleShape)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "←", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.size(14.dp))
                Column {
                    Text(
                        text = "CHOOSE YOUR CHARACTER",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.5.sp
                    )
                    Text(
                        text = "তোমার AI চরিত্র বেছে নাও",
                        color = Color(0xFF94A3B8),
                        fontSize = 13.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(Characters.all, key = { it.id }) { def ->
                    CharacterCard(def = def, onClick = { onSelect(def) })
                }
            }
        }
    }
}

@Composable
private fun CharacterCard(def: CharacterDef, onClick: () -> Unit) {
    val primary = Color(def.primaryColor)
    val secondary = Color(def.secondaryColor)
    val accent = Color(def.accentColor)
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        primary.copy(alpha = 0.16f),
                        Color(0xFF0D1428),
                        Color(0xFF080D1C)
                    )
                )
            )
            .border(
                width = 1.5.dp,
                brush = Brush.linearGradient(colors = listOf(primary, secondary, accent)),
                shape = shape
            )
            .clickable { onClick() }
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Animated preview (entrance + idle), name shown by the character itself.
        AnimatedCharacter(
            character = def,
            state = VoiceUiState.IDLE,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.78f),
            entranceKey = "select-${def.id}",
            showName = true,
            compact = true
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "${def.nameBn} • ${def.roleBn}",
            color = Color(0xFFCBD5E1),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        Spacer(modifier = Modifier.height(8.dp))
        // Select pill in the character's colours.
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Brush.horizontalGradient(colors = listOf(primary, secondary)))
                .padding(horizontal = 22.dp, vertical = 7.dp)
        ) {
            Text(
                text = "SELECT",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 2.sp
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}
