package com.example.core

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.example.data.Customer
import com.example.data.Expense
import com.example.data.Product
import com.example.data.Sale
import com.example.data.Shop
import com.example.data.StockEntry
import com.example.data.Supplier
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

object ExportAndPrintHelper {

    fun generateTextPdfFile(
        context: Context,
        fileName: String,
        title: String,
        subtitle: String,
        lines: List<String>
    ): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "$fileName.pdf")
        val document = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f

        val titlePaint = Paint().apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textSize = 18f
            color = android.graphics.Color.rgb(14, 75, 68)
        }
        val subtitlePaint = Paint().apply {
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textSize = 11f
            color = android.graphics.Color.DKGRAY
        }
        val bodyPaint = Paint().apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textSize = 10f
            color = android.graphics.Color.BLACK
        }

        var pageNumber = 1
        var page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        var canvas = page.canvas
        var y = 48f

        canvas.drawText(title, margin, y, titlePaint)
        y += 18f
        canvas.drawText(subtitle, margin, y, subtitlePaint)
        y += 14f
        canvas.drawLine(margin, y, pageWidth - margin, y, subtitlePaint)
        y += 20f

        for (line in lines) {
            if (y > pageHeight - 40f) {
                document.finishPage(page)
                pageNumber++
                page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                canvas = page.canvas
                y = 48f
            }
            canvas.drawText(line.take(86), margin, y, bodyPaint)
            y += 15f
        }
        document.finishPage(page)

        FileOutputStream(file).use { out ->
            document.writeTo(out)
        }
        document.close()
        return file
    }

    fun printPdfFile(context: Context, pdfFile: File, jobName: String) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder("${jobName}.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    pdfFile.inputStream().use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(jobName, adapter, PrintAttributes.Builder().build())
    }

    fun generateCsvFile(
        context: Context,
        fileName: String,
        headers: List<String>,
        rows: List<List<String>>
    ): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "$fileName.csv")
        val sb = StringBuilder()
        // UTF-8 BOM for Excel compatibility with Pashto/Dari characters
        sb.append('\uFEFF')
        sb.append(headers.joinToString(",") { escapeCsv(it) }).append("\n")
        for (row in rows) {
            sb.append(row.joinToString(",") { escapeCsv(it) }).append("\n")
        }
        file.writeText(sb.toString(), Charsets.UTF_8)
        return file
    }

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.contains(",") || value.contains("\"") || value.contains("\n")
        return if (needsQuotes) "\"${value.replace("\"", "\"\"")}\"" else value
    }

    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun buildSaleReceiptLines(sale: Sale, shopName: String): List<String> {
        val lines = mutableListOf<String>()
        lines += "Shop: $shopName"
        lines += "Invoice: ${sale.invoiceNumber}  |  Status: ${sale.status}"
        lines += "Customer: ${sale.customerName}"
        lines += "Payment: ${sale.paymentMethod}  |  Currency: ${sale.currency}"
        lines += "Date: ${Formatters.formatDateTime(sale.createdAt?.toDate()?.time ?: System.currentTimeMillis())}"
        lines += "------------------------------------------------------------------"
        lines += String.format("%-24s %8s %12s %14s", "Item", "Qty", "Price", "Total")
        lines += "------------------------------------------------------------------"
        sale.parsedItems().forEach { item ->
            lines += String.format(
                "%-24s %8s %12s %14s",
                item.productName.take(24),
                Formatters.formatQty(item.qty),
                Formatters.formatMoney(item.unitPrice, sale.currency),
                Formatters.formatMoney(item.lineTotal, sale.currency)
            )
        }
        lines += "------------------------------------------------------------------"
        lines += "Subtotal:         ${Formatters.formatMoney(sale.subtotal, sale.currency)}"
        lines += "Item Discounts:   ${Formatters.formatMoney(sale.itemDiscountsTotal, sale.currency)}"
        lines += "Invoice Discount: ${Formatters.formatMoney(sale.invoiceDiscount, sale.currency)}"
        lines += "GRAND TOTAL:      ${Formatters.formatMoney(sale.grandTotal, sale.currency)}"
        lines += "Paid Amount:      ${Formatters.formatMoney(sale.paidAmount, sale.currency)}"
        lines += "Remaining Bal:    ${Formatters.formatMoney(sale.remainingBalance, sale.currency)}"
        if (!sale.notes.isNullOrBlank()) {
            lines += "Notes: ${sale.notes}"
        }
        return lines
    }

    fun buildPurchaseReceiptLines(entry: StockEntry, shopName: String): List<String> {
        val lines = mutableListOf<String>()
        lines += "Shop: $shopName"
        lines += "Purchase Invoice: ${entry.invoiceNumber}  |  Status: ${entry.status}"
        lines += "Supplier: ${entry.supplierName}"
        lines += "Currency: ${entry.currency}  |  Date: ${Formatters.formatDate(entry.purchaseDateMillis)}"
        lines += "------------------------------------------------------------------"
        lines += String.format("%-24s %8s %12s %14s", "Product", "Qty", "Rate", "Total")
        lines += "------------------------------------------------------------------"
        entry.parsedItems().forEach { item ->
            lines += String.format(
                "%-24s %8s %12s %14s",
                item.productName.take(24),
                Formatters.formatQty(item.qty),
                Formatters.formatMoney(item.purchaseRate, entry.currency),
                Formatters.formatMoney(item.lineTotal, entry.currency)
            )
        }
        lines += "------------------------------------------------------------------"
        lines += "Subtotal:            ${Formatters.formatMoney(entry.subtotal, entry.currency)}"
        lines += "Discount:            ${Formatters.formatMoney(entry.discount, entry.currency)}"
        lines += "Additional Expenses: ${Formatters.formatMoney(entry.additionalExpenses, entry.currency)}"
        lines += "GRAND TOTAL:         ${Formatters.formatMoney(entry.grandTotal, entry.currency)}"
        lines += "Paid Amount:         ${Formatters.formatMoney(entry.paidAmount, entry.currency)}"
        lines += "Supplier Balance:    ${Formatters.formatMoney(entry.remainingBalance, entry.currency)}"
        if (!entry.notes.isNullOrBlank()) {
            lines += "Notes: ${entry.notes}"
        }
        return lines
    }

    fun createBackupFile(
        context: Context,
        shop: Shop?,
        products: List<Product>,
        suppliers: List<Supplier>,
        customers: List<Customer>,
        sales: List<Sale>,
        stockEntries: List<StockEntry>,
        expenses: List<Expense>
    ): File {
        val dir = File(context.filesDir, "backups").apply { mkdirs() }
        val file = File(dir, "smartstock_backup_${System.currentTimeMillis()}.json")
        val root = JSONObject().apply {
            put("exportedAtMillis", System.currentTimeMillis())
            put("shopName", shop?.name ?: "SmartStock")
            put("defaultCurrency", shop?.defaultCurrency ?: "AFN")
            put("usdToAfnRate", shop?.usdToAfnRate ?: 70.0)
            put("productsCount", products.size)
            put("suppliersCount", suppliers.size)
            put("customersCount", customers.size)
            put("salesCount", sales.size)
            put("stockEntriesCount", stockEntries.size)
            put("expensesCount", expenses.size)
            put("products", JSONArray(products.map { p ->
                JSONObject().apply {
                    put("id", p.id); put("name", p.name); put("sku", p.sku)
                    put("category", p.category); put("unit", p.unit)
                    put("stockQty", p.stockQty); put("purchasePriceAfn", p.purchasePriceAfn)
                    put("sellingPriceAfn", p.sellingPriceAfn); put("active", p.active)
                }
            }))
            put("sales", JSONArray(sales.map { s ->
                JSONObject().apply {
                    put("id", s.id); put("invoiceNumber", s.invoiceNumber)
                    put("customerName", s.customerName); put("grandTotal", s.grandTotal)
                    put("currency", s.currency); put("status", s.status)
                }
            }))
        }
        file.writeText(root.toString(2), Charsets.UTF_8)
        return file
    }
}
