package app.musik

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MusikTheme {
                MusikHome()
            }
        }
    }
}

@Composable
private fun MusikTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Color(0xFFB8C8FF),
            secondary = Color(0xFFB9C7E8),
            background = Color(0xFF090A0D),
            surface = Color(0xFF12141A)
        ),
        content = content
    )
}

@Composable
private fun MusikHome() {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 22.dp, vertical = 28.dp)
        ) {
            Text(
                text = "MUSIK",
                color = Color.White,
                fontSize = 29.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 3.sp
            )
            Text(
                text = "Your sound. Your space.",
                color = Color(0xFF9298A6),
                fontSize = 14.sp
            )

            Spacer(Modifier.height(30.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HomeTile(
                    modifier = Modifier.weight(1f),
                    icon = { Icon(Icons.Rounded.LibraryMusic, null) },
                    title = "Your library",
                    subtitle = "Local music"
                )
                HomeTile(
                    modifier = Modifier.weight(1f),
                    icon = { Icon(Icons.Rounded.Search, null) },
                    title = "Discover",
                    subtitle = "Find music"
                )
            }

            Spacer(Modifier.height(24.dp))

            Text(
                text = "START LISTENING",
                color = Color(0xFF9298A6),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.8.sp
            )
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF151820), RoundedCornerShape(22.dp))
                    .padding(20.dp)
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .background(Color(0xFF252D40), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.Album,
                            contentDescription = null,
                            tint = Color(0xFFB8C8FF)
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Your music starts here",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        "Add your library or connect a supported source.",
                        color = Color(0xFF9298A6),
                        fontSize = 13.sp
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Text(
                "MUSIK  •  0.1.0",
                modifier = Modifier.align(Alignment.CenterHorizontally),
                color = Color(0xFF626977),
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun HomeTile(
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String
) {
    Column(
        modifier = modifier
            .background(Color(0xFF151820), RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .background(Color(0xFF252D40), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides Color(0xFFB8C8FF),
                content = icon
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(title, color = Color.White, fontWeight = FontWeight.SemiBold)
        Text(subtitle, color = Color(0xFF9298A6), fontSize = 12.sp)
    }
}
