package kr.s25.hanmadi

import java.io.File
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DictationTest {
    @get:Rule val temp = TemporaryFolder()
    private val entry = SpeechPack.Entry("test.bin",3,
        "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
    @Test fun warmupDoesNotInstallOrReplaceAnIncompleteVoicePack() {
        val root=temp.newFolder()
        assertNull(SpeechPack.cached(root))
        assertTrue(root.listFiles()!!.isEmpty())
        val pack=File(root,"kanana-asr-v1").apply { mkdirs() }
        val part=File(pack,"K.gguf").apply { writeText("old file") }
        assertNull(SpeechPack.cached(root))
        assertEquals("old file",part.readText())
        assertEquals(listOf(part),pack.listFiles()!!.toList())
    }
    @Test fun verifiedCopyAndBadInput() {
        val dir=temp.newFolder()
        val target=File(dir,entry.name)
        entry.install(target,"abc".byteInputStream())
        for (invalid in listOf("abcd","ab","cba")) {
            assertThrows(IllegalArgumentException::class.java) { entry.install(target,invalid.byteInputStream()) }
            assertEquals("abc",target.readText())
            assertEquals(listOf(entry.name),dir.list()?.toList())
        }
    }
    @Test fun interruptedCopiesDoNotReplaceGemmaOrUserFiles() {
        val root=temp.newFolder()
        val gemma=File(root,LocalModel.FILE).apply { writeText("existing") }
        val pack=File(root,"kanana-asr-v1").apply { mkdirs() }
        val unrelated=File(pack,"other").apply { writeText("keep") }
        val model=File(pack,"K.gguf").apply { writeText("existing") }
        assertThrows(IOException::class.java) {
            entry.install(File(pack,entry.name),object: InputStream() {
                override fun read(): Int = throw IOException()
            })
        }
        assertFalse(File(pack,"test.bin.part").exists())
        SpeechPack.remove(root)
        assertFalse(model.exists())
        assertEquals("existing",gemma.readText())
        assertEquals("keep",unrelated.readText())
    }
    @Test fun recognizerAttributionIsPerResult() {
        val result=LocalModel.Output("테스트","Kanana",50,123)
        assertTrue(Dictation.status(result).contains("Kanana"))
        assertTrue(Dictation.status(result.copy(backend="GPU + 음성")).startsWith("Gemma"))
    }
}
