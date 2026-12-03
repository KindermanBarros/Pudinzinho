package com.kinderman.pudinzinho.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class OrpheusCodecTest {
    @Test fun parsesCustomAudioTokensIntoSevenTokenCodebookFrames() {
        val rawTokens = buildString {
            for (frame in 0 until 4) {
                for (slot in 0 until 7) {
                    val code = (frame * 10 + slot) % 4096
                    val customNumber = 10 + (slot * 4096) + code
                    append("<custom_token_").append(customNumber).append('>')
                }
            }
        }
        val parsed = OrpheusCodec.extractAudioCodes(rawTokens)
        assertEquals(28, parsed.size)
        val unpacked = OrpheusCodec.unpackSnacFrames(parsed)
        assertNotNull(unpacked)
        assertArrayEquals(longArrayOf(0, 10, 20, 30), unpacked!!.codes0)
        assertArrayEquals(longArrayOf(1, 4, 11, 14, 21, 24, 31, 34), unpacked.codes1)
        assertArrayEquals(
            longArrayOf(2, 3, 5, 6, 12, 13, 15, 16, 22, 23, 25, 26, 32, 33, 35, 36),
            unpacked.codes2,
        )
    }

    @Test fun roundTripsSnacCodebooksToPromptTokenTags() {
        val codes0 = longArrayOf(100, 200)
        val codes1 = longArrayOf(101, 104, 201, 204)
        val codes2 = longArrayOf(102, 103, 105, 106, 202, 203, 205, 206)
        val promptTags = OrpheusCodec.packSnacFramesToCustomTokens(codes0, codes1, codes2)
        val extracted = OrpheusCodec.extractAudioCodes(promptTags)
        val unpacked = OrpheusCodec.unpackSnacFrames(extracted)
        assertNotNull(unpacked)
        assertArrayEquals(codes0, unpacked!!.codes0)
        assertArrayEquals(codes1, unpacked.codes1)
        assertArrayEquals(codes2, unpacked.codes2)
    }

    @Test fun formatsZeroShotVoiceClonePromptAndPresetPrompt() {
        val ref = OrpheusVoiceReference(
            transcript = "Oi amor, estou lendo para você.",
            audioTokens = "<custom_token_10><custom_token_4107>",
        )
        val cloned = OrpheusCodec.buildZeroShotPrompt("Era uma vez.", ref)
        assertEquals(
            "<custom_token_3><|begin_of_text|>Oi amor, estou lendo para você.<|eot_id|><custom_token_4><custom_token_5><custom_token_1><custom_token_10><custom_token_4107><custom_token_2><custom_token_6><custom_token_3><|begin_of_text|>Era uma vez.<|eot_id|><custom_token_4><custom_token_5><custom_token_1>",
            cloned,
        )
        val preset = OrpheusCodec.buildPresetPrompt("Hello world.", "tara")
        assertEquals(
            "<custom_token_3><|begin_of_text|>tara: Hello world.<|eot_id|><custom_token_4><custom_token_5><custom_token_1>",
            preset,
        )
    }

    @Test fun rejectsOutOfRangeSnacCodes() {
        val invalid = IntArray(28) { 5000 }.toList()
        assertNull(OrpheusCodec.unpackSnacFrames(invalid))
    }

    @Test fun parsesCustomTokenNumbersForNativeZeroShot() {
        val packed = OrpheusCodec.packSnacFramesToCustomTokens(
            longArrayOf(12),
            longArrayOf(34, 56),
            longArrayOf(78, 90, 11, 22),
        )
        val nums = OrpheusCodec.parseCustomTokenNumbers(packed)
        assertArrayEquals(
            intArrayOf(
                10 + 12,
                10 + 4096 + 34,
                10 + 2 * 4096 + 78,
                10 + 3 * 4096 + 90,
                10 + 4 * 4096 + 56,
                10 + 5 * 4096 + 11,
                10 + 6 * 4096 + 22,
            ),
            nums,
        )
    }
}
