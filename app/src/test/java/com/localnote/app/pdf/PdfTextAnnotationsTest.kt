package com.localnote.app.pdf

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfTextAnnotationsTest {
    @Test fun appendsUnicodeCommentToExistingPage() {
        val file = File.createTempFile("localnote-pdf", ".pdf")
        try {
            val original = StringBuilder("%PDF-1.4\n")
            val objects = listOf(
                "<</Type /Catalog /Pages 2 0 R>>",
                "<</Type /Pages /Kids [3 0 R] /Count 1>>",
                "<</Type /Page /Parent 2 0 R /MediaBox [0 0 100 100]>>",
            )
            val offsets = objects.mapIndexed { index, item ->
                original.length.also { original.append("${index + 1} 0 obj\n$item\nendobj\n") }
            }
            val xref = original.length
            original.append("xref\n0 4\n0000000000 65535 f \n")
            offsets.forEach { original.append(it.toString().padStart(10, '0') + " 00000 n \n") }
            original.append("trailer\n<</Size 4 /Root 1 0 R>>\nstartxref\n$xref\n%%EOF\n")
            file.writeText(original.toString())
            PdfTextAnnotations.append(file, listOf(listOf(PdfComment(14, 20, "É", 0xffeedd33.toInt()))))
            val updated = file.readText()
            assertTrue(updated.startsWith(original))
            assertTrue("/Prev $xref" in updated)
            assertTrue("/Annots [4 0 R]" in updated)
            assertTrue("/Contents <FEFF00C9>" in updated)
        } finally {
            file.delete()
        }
    }
}
