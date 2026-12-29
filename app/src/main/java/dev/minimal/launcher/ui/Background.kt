package dev.minimal.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.minimal.launcher.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** A picture of your own behind the home screen, stored as a copy inside the app. */
object Background {
    fun file(ctx: Context) = File(ctx.filesDir, "background.jpg")

    /** Copy the picked image, scaled down to about the screen size so it costs little memory. */
    fun set(ctx: Context, uri: Uri): Boolean = try {
        val dm = ctx.resources.displayMetrics
        val target = maxOf(dm.widthPixels, dm.heightPixels)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= target) sample *= 2
        val bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        if (bmp == null) false else {
            file(ctx).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            Store.bgVersion = System.currentTimeMillis() // makes the home screen reload it
            true
        }
    } catch (e: Exception) { false }

    fun clear(ctx: Context) { file(ctx).delete(); Store.bgVersion = 0L }
}

/** Draws the picture (if any) with the chosen dimming. Put it first in the home screen's Box. */
@Composable
fun HomeBackground() {
    val ctx = LocalContext.current
    val version = Store.bgVersion
    val bmp by produceState<android.graphics.Bitmap?>(null, version) {
        value = if (version == 0L) null else withContext(Dispatchers.IO) {
            Background.file(ctx).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }
        }
    }
    val b = bmp ?: return
    Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = Store.bgDim / 100f)))
}

/** Settings block for the colour theme screen. */
@Composable
fun ColumnScope.BackgroundPictureSettings() {
    val ctx = LocalContext.current
    val t = LocalT.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && !Background.set(ctx, uri)) ctx.toast("Couldn't open that picture")
    }
    Text("Background picture", fontSize = sz(16))
    Text("Your own picture behind the home screen. Darken it so the text stays readable.", fontSize = sz(12), color = t.dim)
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlineBtn(if (Store.bgVersion == 0L) "Choose picture" else "Change picture", Modifier.weight(1f), filled = true) {
            pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        if (Store.bgVersion != 0L) OutlineBtn("Remove", Modifier.weight(1f)) { Background.clear(ctx) }
    }
    if (Store.bgVersion != 0L) {
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlineBtn("–") { Store.bgDim = (Store.bgDim - 10).coerceAtLeast(0) }
            Text("Darken ${Store.bgDim}%", Modifier.weight(1f), fontSize = sz(15), textAlign = TextAlign.Center)
            OutlineBtn("+") { Store.bgDim = (Store.bgDim + 10).coerceAtMost(90) }
        }
    }
}
