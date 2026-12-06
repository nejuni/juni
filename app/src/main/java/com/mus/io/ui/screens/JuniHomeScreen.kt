package com.nejuni.juni.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun JuniHomeScreen(
    localCount: Int,
    cloudLabel: String,
    likedCount: Int,
    playlistCount: Int,
    onLocal: () -> Unit,
    onCloud: () -> Unit,
    onResume: () -> Unit,
    onShuffleAll: () -> Unit,
    onLiked: () -> Unit,
    onRecent: () -> Unit,
    onPlaylists: () -> Unit,
    onSearch: () -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
) {
    val ink = Color.Black
    val line = Color(0xFF242424)
    Column(Modifier.fillMaxSize().background(ink).verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 24.dp, end = 18.dp, top = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Juni", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            Surface(shape = RoundedCornerShape(28.dp), color = Color(0xFF0D0D0D), border = BorderStroke(1.dp, line)) {
                Row {
                    IconButton(onSearch) { Icon(Icons.Default.Search, "Search", tint = Color.White) }
                    IconButton(onHistory) { Icon(Icons.Default.History, "History", tint = Color.White) }
                    IconButton(onSettings) { Icon(Icons.Default.Settings, "Settings", tint = Color.White) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onResume, Modifier.weight(1f).height(60.dp), shape = CircleShape, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF4F4F4), contentColor = ink)) {
                Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(7.dp)); Text("Resume", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
            OutlinedButton(onShuffleAll, Modifier.weight(1f).height(60.dp), shape = CircleShape, border = BorderStroke(1.dp, line), colors = ButtonDefaults.outlinedButtonColors(containerColor = Color(0xFF0C0C0C), contentColor = Color.White)) {
                Icon(Icons.Default.Shuffle, null); Spacer(Modifier.width(7.dp)); Text("Shuffle all", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
        }
        HomeSection("SOURCES", line)
        HomeRow(Icons.Default.Smartphone, "Local", if (localCount >= 0) "On this device · ${"%,d".format(localCount)} songs" else "On this device · Tap to browse", false, onLocal, line)
        HomeRow(Icons.Default.Cloud, "Cloud", cloudLabel, false, onCloud, line)
        HomeSection("QUICK ACCESS", line)
        HomeRow(Icons.Default.Favorite, "Liked songs", "$likedCount songs", true, onLiked, line)
        HomeRow(Icons.Default.Star, "Recently added", "Recently added to your library", true, onRecent, line)
        HomeRow(Icons.Default.LibraryMusic, "Playlists", "$playlistCount playlists", true, onPlaylists, line)
        Spacer(Modifier.height(170.dp))
    }
}

@Composable private fun HomeSection(title: String, line: Color) {
    Text(title, color = Color(0xFF9A9A9A), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.3.sp,
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, top = 8.dp, bottom = 7.dp))
    HorizontalDivider(color = line)
}

@Composable private fun HomeRow(icon: ImageVector, title: String, subtitle: String, gradient: Boolean, onClick: () -> Unit, line: Color) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 22.dp, end = 22.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 96.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(Modifier.size(76.dp), shape = RoundedCornerShape(16.dp), color = if (gradient) Color(0xFF623B77) else Color(0xFF111111)) {
                Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(31.dp)) }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = Color(0xFF999999), fontSize = 15.sp, maxLines = 1)
            }
            if (!gradient) Icon(Icons.Default.ChevronRight, null, tint = Color(0xFF999999))
        }
        HorizontalDivider(color = line)
    }
}
