package com.ktu.galeriara

import com.ktu.galeriara.nlp.TurkishTextProcessor
import com.ktu.galeriara.nlp.TurkishToVisualEnglish
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun `visual prompt bridge translates turkish visual concepts and avoids indirect season bias`() {
        val beachPlan = TurkishToVisualEnglish.buildPromptPlan("sahil")
        assertTrue(beachPlan.positivePrompts.any { it.contains("beach") })
        assertFalse(beachPlan.isDocumentOrTextQuery)
        assertTrue(beachPlan.explicitSeasonHints.isEmpty())

        val catPlan = TurkishToVisualEnglish.buildPromptPlan("kediler")
        assertTrue(catPlan.positivePrompts.any { it.contains("cat") })
        assertFalse(catPlan.isDocumentOrTextQuery)

        val anitkabirPlan = TurkishToVisualEnglish.buildPromptPlan("anıtkabir")
        assertTrue(anitkabirPlan.positivePrompts.any { it.contains("Anitkabir") })

        val fireworksPlan = TurkishToVisualEnglish.buildPromptPlan("havai fişek gösterisi")
        assertTrue(fireworksPlan.positivePrompts.any { it.contains("fireworks") })

        val alcoholPlan = TurkishToVisualEnglish.buildPromptPlan("alkol")
        assertTrue(alcoholPlan.positivePrompts.any { it.contains("beer") || it.contains("alcohol") })

        val docPlan = TurkishToVisualEnglish.buildPromptPlan("ekran görüntüsü")
        assertTrue(docPlan.isDocumentOrTextQuery)

        val pitchPlan = TurkishToVisualEnglish.buildPromptPlan("halı saha")
        assertTrue(pitchPlan.wasTranslated)
        assertTrue(pitchPlan.positivePrompts.any { it.contains("soccer") || it.contains("football") })

        val chessPlan = TurkishToVisualEnglish.buildPromptPlan("satranç")
        assertTrue(chessPlan.wasTranslated)
        assertTrue(chessPlan.positivePrompts.any { it.contains("chess") })

        val melonPlan = TurkishToVisualEnglish.buildPromptPlan("karpuz")
        assertTrue(melonPlan.wasTranslated)
        assertTrue(melonPlan.positivePrompts.any { it.contains("watermelon") })
    }
}
