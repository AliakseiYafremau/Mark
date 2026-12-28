package presentation

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Shared dimensions for all product surfaces. Material controls retain their accessible touch targets. */
object MarkSpacing {
    val tiny = 4.dp
    val small = 8.dp
    val medium = 12.dp
    val page = 20.dp
    val section = 24.dp
    val contentWidth = 720.dp
}

private val lightPalette = lightColorScheme(
    primary = Color(0xFF006B5F), onPrimary = Color.White,
    primaryContainer = Color(0xFFB4EFE0), onPrimaryContainer = Color(0xFF002B25),
    secondary = Color(0xFF4B635C), secondaryContainer = Color(0xFFD0E8DE), onSecondaryContainer = Color(0xFF102E26),
    tertiary = Color(0xFF745B2E), tertiaryContainer = Color(0xFFFCE0AB), onTertiaryContainer = Color(0xFF291800),
    background = Color(0xFFF8FAF7), onBackground = Color(0xFF191D1B),
    surface = Color(0xFFF8FAF7), onSurface = Color(0xFF191D1B),
    surfaceVariant = Color(0xFFDEE5DF), onSurfaceVariant = Color(0xFF404943),
    surfaceContainerLow = Color(0xFFF1F5F0), surfaceContainer = Color(0xFFEBEFEB),
    surfaceContainerHigh = Color(0xFFE5EAE5), outline = Color(0xFF707A73), outlineVariant = Color(0xFFBEC9C1),
)
private val darkPalette = darkColorScheme(
    primary = Color(0xFF8FD5C4), onPrimary = Color(0xFF00382F),
    primaryContainer = Color(0xFF005145), onPrimaryContainer = Color(0xFFB4EFE0),
    secondary = Color(0xFFB4CCC2), secondaryContainer = Color(0xFF354D45), onSecondaryContainer = Color(0xFFD0E8DE),
    tertiary = Color(0xFFDFC38C), tertiaryContainer = Color(0xFF594219), onTertiaryContainer = Color(0xFFFCE0AB),
    background = Color(0xFF101512), onBackground = Color(0xFFE0E6DF),
    surface = Color(0xFF101512), onSurface = Color(0xFFE0E6DF),
    surfaceVariant = Color(0xFF404943), onSurfaceVariant = Color(0xFFBEC9C1),
    surfaceContainerLow = Color(0xFF191E1A), surfaceContainer = Color(0xFF1D231F),
    surfaceContainerHigh = Color(0xFF282E29), outline = Color(0xFF89948C), outlineVariant = Color(0xFF404943),
)

@Composable
fun MarkTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) darkPalette else lightPalette,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(28.dp),
        ),
        typography = Typography(
            titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
            titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 24.sp),
            bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
            bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
        ),
        content = content,
    )
}

/** Keeps reading and editing comfortable on tablets without changing phone navigation. */
@Composable
fun MarkContent(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = MarkSpacing.contentWidth).fillMaxSize()) { content() }
    }
}

@Composable
fun MarkEmptyState(title: String, description: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(MarkSpacing.section), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MarkSpacing.small)) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(description, style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
fun MarkStatus(message: String, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer) {
        Text(message, Modifier.padding(MarkSpacing.medium), style = MaterialTheme.typography.bodyMedium)
    }
}
