package com.inssaprova.app

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File
import java.util.UUID

internal class TheoryRepository(private val context: Context) {

    private fun directory(subject: String): File =
        File(context.filesDir, "theory/$subject").apply {
            mkdirs()
        }

    fun documents(subject: String): List<File> =
        directory(subject).listFiles()
            .orEmpty()
            .filter { it.isFile && it.extension == "pdf" }
            .sortedBy { it.name.lowercase() }

    fun importPdf(subject: String, uri: Uri): File {
        val originalName = context.contentResolver.query(
            uri, null, null, null, null
        )?.use { cursor ->
            val index = cursor.getColumnIndex(
                OpenableColumns.DISPLAY_NAME
            )
            if (index >= 0 && cursor.moveToFirst())
                cursor.getString(index)
            else null
        } ?: "Resumo.pdf"

        val name = originalName
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .replace(Regex("[\\p{Cntrl}]"), "_")
            .removeSuffix(".pdf")
            .removeSuffix(".PDF")
            .take(120)
            .ifBlank { "Resumo" }

        val folder = directory(subject)
        val temporary = File(
            folder, "${UUID.randomUUID()}.tmp"
        )

        var target = File(folder, "$name.pdf")
        var number = 2

        while (target.exists()) {
            target = File(folder, "$name ($number).pdf")
            number++
        }

        try {
            val input = context.contentResolver
                .openInputStream(uri)
                ?: error("Não foi possível abrir o PDF.")

            input.use { source ->
                temporary.outputStream().use { output ->
                    source.copyTo(output)
                }
            }

            ParcelFileDescriptor.open(
                temporary,
                ParcelFileDescriptor.MODE_READ_ONLY
            ).use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    require(renderer.pageCount > 0) {
                        "PDF sem páginas."
                    }
                }
            }

            check(temporary.renameTo(target)) {
                "Não foi possível salvar o PDF."
            }

            return target
        } finally {
            temporary.delete()
        }
    }

    fun delete(file: File): Boolean = file.delete()
}
