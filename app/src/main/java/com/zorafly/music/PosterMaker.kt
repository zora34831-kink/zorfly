package com.zorafly.music

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color as AColor
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min

@Composable
internal fun PosterMakerScreen(tracks: List<Track>, onBack: () -> Unit) {
    val context = LocalContext.current
    val selected = remember { mutableStateListOf<Track>() }
    var ratio by remember { mutableStateOf("9:16 TikTok") }
    var dim by remember { mutableFloatStateOf(17f) }
    var blur by remember { mutableFloatStateOf(0f) }
    var glow by remember { mutableFloatStateOf(35f) }
    var savedMessage by remember { mutableStateOf("") }

    val poster = remember(selected.toList(), ratio, dim, blur, glow) {
        if (selected.isNotEmpty()) PosterRenderer.render(context, selected.toList(), ratio, dim, blur, glow) else null
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Kembali") }
            Column(Modifier.weight(1f)) {
                Text("Poster lagu", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Pilih maksimal 5 lagu", color = Color.LightGray, fontSize = 12.sp)
            }
            Text("${selected.size}/5", color = Color(0xFFC8B8FF), fontWeight = FontWeight.Bold)
        }

        Box(
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = 18.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(22.dp)).background(Color(0xFF17131A)),
            contentAlignment = Alignment.Center
        ) {
            if (poster != null) {
                Image(bitmap = poster.asImageBitmap(), contentDescription = "Pratinjau poster lagu", modifier = Modifier.fillMaxHeight().fillMaxWidth())
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Image, null, tint = Color(0xFFC8B8FF), modifier = Modifier.size(48.dp))
                    Text("Poster akan muncul di sini", color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text("Pilih lagu dari daftar di bawah", color = Color.LightGray, fontSize = 12.sp)
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("9:16 TikTok", "16:9").forEach { item ->
                FilterChip(selected = ratio == item, onClick = { ratio = item }, label = { Text(item) })
            }
            Spacer(Modifier.weight(1f))
            Button(onClick = {
                poster?.let {
                    val name = "ZORFLY_Poster_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".jpg"
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, name)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                        if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/ZORFLY")
                    }
                    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    val success = runCatching {
                        uri?.let { out -> context.contentResolver.openOutputStream(out)?.use { stream -> it.compress(Bitmap.CompressFormat.JPEG, 95, stream) } } ?: false
                    }.getOrDefault(false)
                    if (!success && uri != null) context.contentResolver.delete(uri, null, null)
                    savedMessage = if (success) "Poster tersimpan di Galeri / Pictures / ZORFLY" else "Gagal menyimpan poster"
                }
            }, enabled = poster != null) {
                Icon(Icons.Default.Save, null)
                Spacer(Modifier.width(6.dp))
                Text("Simpan")
            }
        }

        if (savedMessage.isNotBlank()) Text(savedMessage, color = Color(0xFFC8B8FF), fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))

        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text("Latar gelap  ${dim.toInt()}%", fontWeight = FontWeight.SemiBold)
            Slider(value = dim, onValueChange = { dim = it }, valueRange = 0f..80f)
            Text("Kabur  ${blur.toInt()}%", fontWeight = FontWeight.SemiBold)
            Slider(value = blur, onValueChange = { blur = it }, valueRange = 0f..100f)
            Text("Cahaya kartu  ${glow.toInt()}%", fontWeight = FontWeight.SemiBold)
            Slider(value = glow, onValueChange = { glow = it }, valueRange = 0f..100f)
        }

        Text("Pilih lagu (${selected.size}/5)", fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 6.dp))
        LazyColumn(Modifier.heightIn(max = 190.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
            items(tracks) { track ->
                val checked = selected.contains(track)
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (checked) Color(0x443F365C) else Color(0xFF171D2A))
                        .clickable {
                            if (checked) selected.remove(track)
                            else if (selected.size < 5) selected.add(track)
                        }.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(track.title, color = Color.White, maxLines = 1, fontWeight = FontWeight.SemiBold)
                        Text(track.artist, color = Color.LightGray, fontSize = 12.sp, maxLines = 1)
                    }
                    if (checked) Icon(Icons.Default.CheckCircle, null, tint = Color(0xFFC8B8FF))
                    else Text(if (selected.size >= 5) "Penuh" else "Pilih", color = Color.LightGray, fontSize = 12.sp)
                }
            }
        }
    }
}

private object PosterRenderer {
    fun render(context: Context, tracks: List<Track>, ratio: String, dim: Float, blur: Float, glow: Float): Bitmap {
        val landscape = ratio == "16:9"
        val width = if (landscape) 1920 else 1080
        val height = if (landscape) 1080 else 1920
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        bgPaint.shader = android.graphics.LinearGradient(0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(AColor.rgb(48, 31, 32), AColor.rgb(16, 14, 21), AColor.rgb(40, 27, 35)), null, android.graphics.Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)
        val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb((dim / 100f * 220).toInt(), 0, 0, 0) }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shade)

        val cardW = if (landscape) 300f else 330f
        val cardH = if (landscape) 610f else 450f
        val positions = if (landscape) {
            val gap = 42f
            val total = tracks.size * cardW + (tracks.size - 1) * gap
            val start = (width - total) / 2f
            tracks.indices.map { Pair(start + it * (cardW + gap), (height - cardH) / 2f) }
        } else {
            when (tracks.size) {
                1 -> listOf(Pair((width-cardW)/2f, (height-cardH)/2f))
                2 -> listOf(Pair(105f, 390f), Pair(645f, 390f))
                3 -> listOf(Pair(85f, 260f), Pair(665f, 260f), Pair((width-cardW)/2f, 740f))
                4 -> listOf(Pair(75f, 280f), Pair(675f, 280f), Pair(75f, 1080f), Pair(675f, 1080f))
                else -> listOf(Pair(75f, 240f), Pair(675f, 240f), Pair((width-cardW)/2f, 690f), Pair(75f, 1140f), Pair(675f, 1140f))
            }
        }

        tracks.forEachIndexed { index, track ->
            val (x, y) = positions[index]
            val card = RectF(x, y, x + cardW, y + cardH)
            if (blur > 0f) {
                val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = 0x66B9A7FF
                    maskFilter = BlurMaskFilter(blur * 0.9f, BlurMaskFilter.Blur.NORMAL)
                }
                canvas.drawRoundRect(RectF(card.left - 18f, card.top - 18f, card.right + 18f, card.bottom + 18f), 46f, 46f, halo)
            }
            val cardSave = canvas.save()
            val tilt = when (index % 3) { 0 -> -3.5f; 1 -> 3.5f; else -> 0f }
            canvas.rotate(tilt, card.centerX(), card.centerY())
            val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AColor.rgb(27, 31, 42)
                setShadowLayer(32f * glow / 100f, 0f, 16f, AColor.argb(110, 235, 220, 255))
            }
            canvas.drawRoundRect(card, 34f, 34f, cardPaint)
            val inner = RectF(x + 18f, y + 18f, x + cardW - 18f, y + cardH - 18f)
            val coverRect = RectF(inner.left, inner.top, inner.right, inner.top + cardW - 36f)
            val art = loadArt(context, track.albumArt)
            if (art != null) {
                val save = canvas.save()
                val path = android.graphics.Path().apply { addRoundRect(coverRect, 22f, 22f, android.graphics.Path.Direction.CW) }
                canvas.clipPath(path)
                val scale = maxOf(coverRect.width() / art.width, coverRect.height() / art.height)
                val dw = art.width * scale
                val dh = art.height * scale
                val dst = RectF(coverRect.centerX()-dw/2, coverRect.centerY()-dh/2, coverRect.centerX()+dw/2, coverRect.centerY()+dh/2)
                canvas.drawBitmap(art, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                canvas.restoreToCount(save)
            } else {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = android.graphics.LinearGradient(coverRect.left, coverRect.top, coverRect.right, coverRect.bottom, intArrayOf(0xFF51466F.toInt(), 0xFF23445A.toInt()), null, android.graphics.Shader.TileMode.CLAMP) }
                canvas.drawRoundRect(coverRect, 22f, 22f, p)
                drawText(canvas, "♫", coverRect.centerX(), coverRect.centerY()+42f, cardW*.48f, AColor.WHITE, true)
            }
            drawText(canvas, track.title.take(24), inner.left + 5f, coverRect.bottom + 52f, 30f, AColor.WHITE, true)
            drawText(canvas, track.artist.take(28), inner.left + 5f, coverRect.bottom + 91f, 23f, 0xFFB9C0CC.toInt(), false)
            val lineY = card.bottom - 92f
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF8B91A0.toInt(); strokeWidth = 5f; strokeCap = Paint.Cap.ROUND }
            canvas.drawLine(inner.left + 5f, lineY, inner.right - 5f, lineY, linePaint)
            drawText(canvas, "◀      ▶      ▶", card.centerX(), card.bottom - 35f, 31f, AColor.WHITE, true)
            canvas.restoreToCount(cardSave)
        }
        drawText(canvas, "ZORFLY", width/2f, height - 52f, 34f, 0xFFE3D8FF.toInt(), true)
        return bitmap
    }

    private fun loadArt(context: Context, uri: Uri?): Bitmap? = runCatching {
        if (uri == null) return null
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
    }.getOrNull()

    private fun drawText(canvas: Canvas, text: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
            setShadowLayer(5f, 0f, 2f, AColor.BLACK)
        }
        canvas.drawText(text, x, y, paint)
    }
}
