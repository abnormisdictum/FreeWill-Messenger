package freewill.drawing

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import freewill.contracts.Sim
import freewill.contracts.View

/** The SIM that the message goes from: a small card with its number. A tap takes the next one, holding it shows them all. There is none with one SIM. */
@Composable
internal fun SimButton(view: View, now: Sim?, onChoose: (Sim) -> Unit) {
    if (view.sims.size < 2) return
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier.size(48.dp).clip(CircleShape).combinedClickable(role = Role.Button, onClickLabel = "Take the next SIM", onLongClickLabel = "Show the SIMs", onLongClick = { open = true }) { onChoose(view.sims[(view.sims.indexOf(now) + 1) % view.sims.size]) }
                .clearAndSetSemantics { contentDescription = if (now == null) "No SIM chosen" else "Texts with ${now.name}" },
            contentAlignment = Alignment.Center,
        ) { SimCard(view, now, 26.dp, if (now == view.usualSim) LocalPalette.current.ink else LocalPalette.current.accent) }
        Menu(open, { open = false }) { item -> view.sims.forEach { sim -> item(sim.name + if (sim == view.usualSim) ", set in Android" else "", if (sim == now) Icons.check else Icons.sim) { onChoose(sim) } } }
    }
}

/** A SIM card with its number on it, or a question mark. */
@Composable
private fun SimCard(view: View, sim: Sim?, size: Dp, colour: Color) = Box(Modifier.size(size), contentAlignment = Alignment.Center) {
    Icon(Icons.sim, null, Modifier.size(size), tint = colour)
    Text(if (sim == null) "?" else "${view.sims.indexOf(sim) + 1}", Modifier.padding(top = 2.dp), style = Type.heading.copy(fontSize = (size.value * .46f).sp, lineHeight = (size.value * .5f).sp), color = colour)
}
