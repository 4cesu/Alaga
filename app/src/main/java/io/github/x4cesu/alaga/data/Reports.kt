package io.github.x4cesu.alaga.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import io.github.x4cesu.alaga.domain.distanceText
import io.github.x4cesu.alaga.domain.moneyText
import io.github.x4cesu.alaga.kit.longDate
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// A4 in points.
private const val WIDTH = 595
private const val HEIGHT = 842
private const val MARGIN = 48f
private const val DATE_WIDTH = 90f
private const val COST_WIDTH = 90f

/** The service history of one thing, useful when it is sold. */
class Reports(private val context: Context, private val pictures: Pictures) {
    private val shared = File(context.cacheDir, "shared")

    suspend fun historyToShare(data: CareData, thing: ThingRow, today: LocalDate, currency: String): Uri = withContext(Dispatchers.IO) {
        shared.deleteRecursively()
        shared.mkdirs()
        val safe = thing.name.map { if (it.isLetterOrDigit()) it else '-' }.joinToString("").trim('-').ifEmpty { "Service" }
        val file = File(shared, "$safe-history-$today.pdf")
        val photo = thing.photo.takeIf { it.isNotEmpty() }?.let { pictures.load(it, 900) }
        val pdf = PdfDocument()
        try {
            History(pdf, data, thing, today, currency, photo).draw()
            file.outputStream().use(pdf::writeTo)
        } finally {
            pdf.close()
        }
        FileProvider.getUriForFile(context, context.packageName + ".files", file)
    }
}

private class History(
    private val pdf: PdfDocument, private val data: CareData, private val thing: ThingRow, private val today: LocalDate, private val currency: String, private val photo: Bitmap?,
) {
    private val body = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10.5f; color = 0xFF14273F.toInt() }
    private val quiet = TextPaint(body).apply { color = 0xFF53637A.toInt() }
    private val bold = TextPaint(body).apply { typeface = Typeface.DEFAULT_BOLD }
    private val title = TextPaint(bold).apply { textSize = 22f }
    private val rule = Paint().apply { color = 0xFFDCE1E8.toInt(); strokeWidth = 1f }
    private var number = 0
    private var page: PdfDocument.Page = newPage()
    private var y = MARGIN

    private fun newPage() = pdf.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, ++number).create())

    private fun layout(text: String, paint: TextPaint, width: Float, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL) =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt()).setAlignment(align).build()

    private fun put(text: StaticLayout, x: Float, top: Float) {
        page.canvas.save()
        page.canvas.translate(x, top)
        text.draw(page.canvas)
        page.canvas.restore()
    }

    private fun room(height: Float) {
        if (y + height <= HEIGHT - MARGIN) return
        finishPage()
        page = newPage()
        y = MARGIN
    }

    private fun finishPage() {
        page.canvas.drawText("${thing.name}, page $number", MARGIN, HEIGHT - MARGIN / 2, quiet)
        pdf.finishPage(page)
    }

    private fun paragraph(text: String, paint: TextPaint, space: Float = 4f) {
        val made = layout(text, paint, WIDTH - 2 * MARGIN)
        room(made.height.toFloat())
        put(made, MARGIN, y)
        y += made.height + space
    }

    fun draw() {
        paragraph(thing.name, title, 2f)
        paragraph("Service history, ${longDate(today)}", quiet, 12f)
        if (photo != null) {
            val height = minOf(180f, (WIDTH - 2 * MARGIN) * photo.height / photo.width)
            page.canvas.drawBitmap(photo, null, RectF(MARGIN, y, MARGIN + height * photo.width / photo.height, y + height), Paint(Paint.FILTER_BITMAP_FLAG))
            y += height + 12
        }
        if (thing.model.isNotEmpty()) paragraph("Model: ${thing.model}", body)
        thing.bought?.let { paragraph("Bought: ${longDate(LocalDate.parse(it))}", body) }
        data.odometers(thing.id).lastOrNull()?.let { paragraph("Odometer: ${distanceText(it.odometer ?: 0)} on ${longDate(it.date)}", body) }
        val services = data.servicesOf(thing.id)
        paragraph("Total spent: ${moneyText(services.sumOf { it.cost }, currency)}", bold, 14f)
        if (services.isEmpty()) paragraph("Nothing recorded yet.", quiet)
        services.forEach(::service)
        finishPage()
    }

    private fun service(row: ServiceRow) {
        val middle = WIDTH - 2 * MARGIN - DATE_WIDTH - COST_WIDTH
        val name = layout(row.name, bold, middle - 12)
        val detail = listOfNotNull(row.odometer?.let(::distanceText), row.shop.ifEmpty { null }, row.note.ifEmpty { null }).joinToString(", ")
        val more = if (detail.isEmpty()) null else layout(detail, quiet, middle - 12)
        val height = name.height + (more?.height ?: 0) + 16f
        room(height)
        page.canvas.drawLine(MARGIN, y, WIDTH - MARGIN, y, rule)
        put(layout(longDate(LocalDate.parse(row.date)), body, DATE_WIDTH), MARGIN, y + 8)
        put(name, MARGIN + DATE_WIDTH, y + 8)
        more?.let { put(it, MARGIN + DATE_WIDTH, y + 8 + name.height) }
        if (row.cost > 0) put(layout(moneyText(row.cost, currency), body, COST_WIDTH, Layout.Alignment.ALIGN_OPPOSITE), WIDTH - MARGIN - COST_WIDTH, y + 8)
        y += height
    }
}
