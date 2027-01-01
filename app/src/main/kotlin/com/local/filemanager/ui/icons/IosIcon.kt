package com.local.filemanager.ui.icons

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.local.filemanager.R

private data class Lens(val sky: Long, val base: Long, val glyph: ImageVector, val art: Int = 0)

private fun lens(name: String) = when (name) {
  "settings", "preferences" -> Lens(0xffe6e9ee, 0xff687789, Icons.Rounded.Settings, R.drawable.aqua_settings)
  "text", "documents", "file" -> Lens(0xffffcc39, 0xffed7612, Icons.Rounded.Description)
  "home", "launcher" -> Lens(0xff86d7fd, 0xff075a91, Icons.Rounded.Home)
  "smart", "pinned", "favorites" -> Lens(0xfffcd644, 0xffd36200, Icons.Rounded.Star)
  "tabs" -> Lens(0xffb6cadd, 0xff17325c, Icons.Rounded.FilterNone)
  "camera" -> Lens(0xffa6b0bd, 0xff293a4c, Icons.Rounded.PhotoCamera)
  "edit" -> Lens(0xfff2ae3b, 0xffbe5124, Icons.Rounded.Edit)
  "drive" -> Lens(0xffa4bed9, 0xff314c6d, Icons.Rounded.Storage)
  "storage" -> Lens(0xff6ba5fa, 0xff0f327c, Icons.Rounded.PieChart)
  "audio", "disc", "music" -> Lens(0xffffd641, 0xffee5800, Icons.Rounded.MusicNote)
  "image", "pictures" -> Lens(0xff52bcf5, 0xff16469a, Icons.Rounded.Photo, R.drawable.aqua_image)
  "video", "movies" -> Lens(0xff526675, 0xff090d1d, Icons.Rounded.Movie, R.drawable.aqua_video)
  "downloads", "update" -> Lens(0xff79ec48, 0xff05930c, Icons.Rounded.ArrowCircleDown)
  "network", "language" -> Lens(0xff7be5ff, 0xff0350ac, Icons.Rounded.Public)
  "apps", "applications" -> Lens(0xff1a9eee, 0xff003998, Icons.Rounded.Apps)
  "new" -> Lens(0xff7ad8fc, 0xff094b9e, Icons.Rounded.NewReleases)
  "recent", "history" -> Lens(0xff485c77, 0xff030608, Icons.Rounded.Schedule)
  "bell" -> Lens(0xffed795c, 0xffa30319, Icons.Rounded.Notifications)
  "tags" -> Lens(0xfff45644, 0xff9f0300, Icons.Rounded.Sell)
  "trash" -> Lens(0xffc9d7e5, 0xff516177, Icons.Rounded.Delete, R.drawable.aqua_trash)
  "appearance" -> Lens(0xffee5469, 0xff871a44, Icons.Rounded.Palette)
  "remote" -> Lens(0xffb481f1, 0xff48118e, Icons.Rounded.Computer)
  "search" -> Lens(0xff485272, 0xff141820, Icons.Rounded.Search)
  "details" -> Lens(0xff79c9ff, 0xff164f96, Icons.Rounded.Info)
  "archive", "zips" -> Lens(0xffeec056, 0xff7c4f06, Icons.Rounded.FolderZip)
  "pdf" -> Lens(0xfffc634b, 0xff9b0307, Icons.Rounded.PictureAsPdf)
  else -> Lens(0xff69c6ff, 0xff085ba1, Icons.Rounded.Folder)
}

@Composable
internal fun IosIcon(name: String, modifier: Modifier) {
  val tile = remember(name) { lens(name) }
  val shape = RoundedCornerShape(19)
  val fill = remember(tile) { Brush.verticalGradient(listOf(Color(tile.sky), Color(tile.base))) }
  Box(modifier.aspectRatio(1f).shadow(1.dp, shape).background(fill)
    .border(.6.dp, Color.Black.copy(.35f), shape).clip(shape).drawWithCache {
      val curve = Path().apply {
        lineTo(size.width, 0f)
        lineTo(size.width, size.height * .36f)
        quadraticTo(size.width / 2f, size.height * .59f, 0f, size.height * .36f)
        close()
      }
      val gloss = Brush.verticalGradient(listOf(Color.White.copy(.65f), Color.White.copy(.10f)), endY = size.height / 2f)
      onDrawWithContent { drawContent(); drawPath(curve, gloss) }
    }, contentAlignment = Alignment.Center) {
    if (tile.art != 0) Image(painterResource(tile.art), null, Modifier.fillMaxSize(.94f))
    else {
      Icon(tile.glyph, null, Modifier.fillMaxSize(.78f).offset(y = .8.dp), tint = Color.Black.copy(.4f))
      Icon(tile.glyph, null, Modifier.fillMaxSize(.78f), tint = Color.White)
    }
  }
}
