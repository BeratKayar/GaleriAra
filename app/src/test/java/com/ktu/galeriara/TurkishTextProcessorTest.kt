package com.ktu.galeriara

import com.ktu.galeriara.nlp.TurkishTextProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TurkishTextProcessorTest {

    @Test
    fun `turkish lowercasing and folding handles dotted and dotless I properly`() {
        assertEquals("istanbul isik gunesli", TurkishTextProcessor.foldTurkish("İSTANBUL IŞIK GÜNEŞLİ"))
        assertEquals("cicek bahcesi", TurkishTextProcessor.foldTurkish("Çiçek Bahçesi"))
    }

    @Test
    fun `stemmer strips common turkish suffixes without corrupting short roots`() {
        assertEquals("sahil", TurkishTextProcessor.stemTurkish("sahildeki"))
        assertEquals("dag", TurkishTextProcessor.stemTurkish("daglarda"))
        assertEquals("kar", TurkishTextProcessor.stemTurkish("kar"))
        assertEquals("yaz", TurkishTextProcessor.stemTurkish("yaz"))
    }

    @Test
    fun `query parser expands compound sunset concepts and color hints`() {
        val parsed = TurkishTextProcessor.parseQuery("Sahildeki gün batımı fotoğraflarını göster")
        assertTrue("gunbatimi" in parsed.expandedTerms)
        assertTrue("turuncu" in parsed.expandedTerms)
        assertTrue("sahil" in parsed.expandedTerms)
        assertTrue("turuncu" in parsed.colorHints)
        assertTrue("goster" !in parsed.normalizedTokens)
    }
}
